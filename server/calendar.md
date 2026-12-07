# Google Calendar Integration (Server)

## 1. Overview
The Pending backend supports optional, one-way synchronization from Pending tasks to **Google Calendar** using Google OAuth 2.0 and the Google Calendar API v3.

Key design behaviors:
* **Independent Google Account Linking:** Because Pending accounts can be registered with any email provider (e.g., `@wayne.edu`, Outlook, Yahoo), users link any Google account separately via Google OAuth (`prompt=select_account consent`). The linked `google_email` is stored in `google_calendar_integrations` independently of `pending_users.email`.
* **Opt-In (Disabled by Default):** Linking a Google account stores `sync_enabled = false`. No tasks are written to Google Calendar until the user explicitly enables calendar sync via `PUT /api/calendar/toggle`.
* **Expected Response Date Driven:** Calendar events are scheduled strictly on the task's `expectedResponseDate` as all-day events—not on task reminders. Tasks without an `expectedResponseDate` are not synced.
* **Non-Blocking Async Sync:** Calendar API calls execute asynchronously (`@Async`), so `POST /api/items`, `PUT /api/items/{id}`, and `DELETE /api/items/{id}` return immediately without waiting on external Google network requests.
* **Encrypted Token Storage:** Google OAuth access and refresh tokens are encrypted at rest with **AES-256-GCM** before being persisted to Supabase.

---

## 2. Google Cloud Console Setup
1. Open [Google Cloud Console](https://console.cloud.google.com/) and select or create a project.
2. Navigate to **APIs & Services → Library** and enable the **Google Calendar API**.
3. Configure **Google Auth Platform → Audience / OAuth consent screen**:
    * Set User Type to **External** (leave in **Testing** mode during development).
    * Add the following scopes:
        * `openid`
        * `email`
        * `https://www.googleapis.com/auth/calendar.events`
    * Under **Test users**, add any Google/Gmail accounts you plan to test with (they do not need to match your Pending account email).
4. Navigate to **Clients → Create Client → Web application**:
    * Add Authorized Redirect URI:
      ```text
      http://localhost:8080/api/calendar/callback
      ```
    * Save the generated **Client ID** and **Client Secret**.

---

## 3. Server Configuration
Add these properties to `server/src/main/resources/application.properties` and supply their values via environment variables (e.g., in `server/run-server.sh`):

```properties
google.oauth.client-id=${GOOGLE_CLIENT_ID}
google.oauth.client-secret=${GOOGLE_CLIENT_SECRET}
google.oauth.redirect-uri=${GOOGLE_REDIRECT_URI:http://localhost:8080/api/calendar/callback}
google.token.encryption-key=${GOOGLE_TOKEN_ENCRYPTION_KEY}
```

### Environment Variables
| Variable | Required | Description |
|---|---|---|
| `GOOGLE_CLIENT_ID` | Yes | OAuth 2.0 Web Client ID from Google Cloud Console. |
| `GOOGLE_CLIENT_SECRET` | Yes | OAuth 2.0 Web Client Secret from Google Cloud Console. |
| `GOOGLE_REDIRECT_URI` | No | OAuth callback URL. Defaults to `http://localhost:8080/api/calendar/callback`. |
| `GOOGLE_TOKEN_ENCRYPTION_KEY` | Yes | Base64-encoded 32-byte (256-bit) key used for AES-256-GCM token encryption and HMAC-SHA256 OAuth state signing. |

Generate a 256-bit encryption key locally with:
```bash
openssl rand -base64 32
```

---

## 4. Architecture & Server Components

| File | Responsibility |
|---|---|
| `PendingApplication.java` | Enables Spring async execution via `@EnableAsync` alongside `@EnableScheduling`. |
| `model/GoogleCalendarIntegration.java` | JPA entity mapped to `google_calendar_integrations` (`user_id`, `google_account_id`, `google_email`, encrypted tokens, `token_expires_at`, `calendar_id`, `sync_enabled`). |
| `repository/GoogleCalendarIntegrationRepository.java` | Spring Data JPA repository keyed by `userId`. |
| `model/PendingItem.java` | Stores `googleCalendarEventId` (`tasks.google_calendar_event_id`) to link a task to its Google Calendar event. |
| `repository/PendingItemRepository.java` | Exposes `updateGoogleCalendarEventId(taskId, eventId)` for targeted event-ID updates without overwriting concurrent task edits. |
| `service/TokenEncryptionService.java` | Encrypts/decrypts OAuth tokens using AES-256-GCM with random 12-byte IVs and signs/verifies 10-minute expiring OAuth `state` parameters via HMAC-SHA256. |
| `service/GoogleCalendarService.java` | Manages OAuth authorization URLs, token exchange/refresh, Google UserInfo lookups, sync toggle, disconnect cleanup, and async Google Calendar CRUD via Java `HttpClient`. |
| `controller/GoogleCalendarController.java` | Exposes `/api/calendar/**` endpoints scoped to `@AuthenticationPrincipal Long userId`. |
| `config/SecurityConfig.java` | Permits unauthenticated `GET /api/calendar/callback` (verified by HMAC-signed `state`) while requiring a valid JWT for all other `/api/calendar/**` routes. |
| `controller/PendingController.java` | Invokes `syncTaskAsync` after task creation/update and `deleteTaskEventAsync` after task soft-deletion. |

---

## 5. Sync Rules & Event Format

### When Sync Triggers
* **Task Created (`POST /api/items`):** If the user has a linked Google account, `syncEnabled == true`, and `expectedResponseDate != null`, creates an all-day event and saves the returned ID in `tasks.google_calendar_event_id`.
* **Task Updated (`PUT /api/items/{id}`):**
    * Updates the existing event in place if `google_calendar_event_id` is present (and recreates it automatically if the event was manually deleted in Google Calendar and returns `404`/`410`).
    * Deletes the existing calendar event and clears `google_calendar_event_id` if `expectedResponseDate` is removed (`null`).
* **Task Soft-Deleted (`DELETE /api/items/{id}`):** Deletes the linked event from Google Calendar and clears `google_calendar_event_id`.
* **Token Refresh & Revocation:** Before each Calendar API call, `GoogleCalendarService` checks if `tokenExpiresAt` is within 2 minutes of expiring and automatically refreshes the access token using the encrypted refresh token. If Google responds with `invalid_grant` (e.g., user revoked app access in Google settings), `sync_enabled` is automatically set back to `false`.

### Event Payload Mapping
All-day events in Google Calendar API v3 require an exclusive `end.date`, so `end.date` is set to `expectedResponseDate + 1 day`.

| Google Calendar Field | Source in `PendingItem` |
|---|---|
| `summary` | `title` (prefixed with `[Resolved] ` when `status == 3` or `resolvedAt != null`) |
| `start.date` | `expectedResponseDate` (`YYYY-MM-DD`) |
| `end.date` | `expectedResponseDate.plusDays(1)` (`YYYY-MM-DD`) |
| `description` | Formatted multi-line block containing `Waiting On`, `Category`, `Status`, `Priority`, `Start Date`, `Expected Response Date`, and `Notes` |

Example generated event payload:
```json
{
  "summary": "Follow up on internship application",
  "description": "Waiting On: TechCorp HR\nCategory: WORK\nStatus: Pending\nPriority: High\nStart Date: 2026-12-03\nExpected Response Date: 2026-12-10\n\nNotes:\nSubmitted technical assessment on Wednesday",
  "start": {
    "date": "2026-12-10"
  },
  "end": {
    "date": "2026-12-11"
  }
}
```

---

## 6. API Endpoints (`GoogleCalendarController`)

All endpoints except `GET /api/calendar/callback` require:
```http
Authorization: Bearer <JWT_TOKEN>
```

### 1. Get Google OAuth Authorization URL
`GET /api/calendar/auth-url`

Generates a Google Sign-In consent URL with an HMAC-signed `state` token tied to the authenticated user. Use this for browser or Android Custom Tab OAuth flows.

Example response (`200 OK`):
```json
{
  "authUrl": "[https://accounts.google.com/o/oauth2/v2/auth?client_id=...&redirect_uri=...&response_type=code&scope=...&access_type=offline&prompt=select_account+consent&state=](https://accounts.google.com/o/oauth2/v2/auth?client_id=...&redirect_uri=...&response_type=code&scope=...&access_type=offline&prompt=select_account+consent&state=)..."
}
```

---

### 2. Google OAuth Callback
`GET /api/calendar/callback?code={authCode}&state={signedState}`

Public callback invoked by Google after the user completes consent. Verifies the HMAC signature and 10-minute expiration on `state`, exchanges `code` for tokens, fetches the user's Google profile, and saves the encrypted integration with `syncEnabled: false`.

Example response (`200 OK`):
```json
{
  "connected": true,
  "syncEnabled": false,
  "googleEmail": "user@gmail.com"
}
```

---

### 3. Direct Authorization Code Exchange (Mobile Client Flow)
`POST /api/calendar/connect`

Exchanges a server auth code obtained directly on Android (e.g., via Google Play Services `AuthorizationClient`) for tokens and links the Google account to the authenticated Pending user.

Example request:
```json
{
  "authCode": "4/0AeanS0...",
  "redirectUri": ""
}
```

Example response (`200 OK`):
```json
{
  "connected": true,
  "syncEnabled": false,
  "googleEmail": "user@gmail.com"
}
```

---

### 4. Get Calendar Integration Status
`GET /api/calendar/status`

Returns whether the user has a linked Google account, which Google email is linked, and whether syncing is enabled.

Example response when not linked (`200 OK`):
```json
{
  "connected": false,
  "syncEnabled": false,
  "googleEmail": null
}
```

Example response when linked and enabled (`200 OK`):
```json
{
  "connected": true,
  "syncEnabled": true,
  "googleEmail": "user@gmail.com"
}
```

---

### 5. Toggle Calendar Sync On / Off
`PUT /api/calendar/toggle`

Enables or disables automatic Google Calendar syncing for the authenticated user. Returns `400 Bad Request` if no Google account has been linked yet.

Example request:
```json
{
  "enabled": true
}
```

Example response (`200 OK`):
```json
{
  "connected": true,
  "syncEnabled": true,
  "googleEmail": "user@gmail.com"
}
```

---

### 6. Sync All Existing Active Tasks
`POST /api/calendar/sync-all`

Backfills all non-deleted tasks owned by the user that have a non-null `expectedResponseDate` into Google Calendar. Returns `400 Bad Request` if no account is linked or sync is disabled.

Example response (`200 OK`):
```json
{
  "syncedTasks": 4
}
```

---

### 7. Disconnect Google Account
`DELETE /api/calendar/disconnect`

Removes the user's row from `google_calendar_integrations` (wiping encrypted tokens) and clears `google_calendar_event_id` on their active tasks so reconnecting starts fresh.

Example response (`200 OK`):
```text
Google Calendar disconnected.
```

---

## 7. End-to-End Server Testing (`cmd.exe`)

1. **Log in with a non-Google Pending account to obtain a JWT:**
   ```cmd
   curl -X POST "http://localhost:8080/api/auth/login" -H "Content-Type: application/json" -d "{\"email\":\"ib4151@wayne.edu\",\"password\":\"ThisIsAPassword12!\"}"
   ```

2. **Request the Google Sign-In URL:**
   ```cmd
   curl -X GET "http://localhost:8080/api/calendar/auth-url" -H "Authorization: Bearer <YOUR_JWT>"
   ```

3. **Authorize in a browser:**
   Open the returned `authUrl` in your browser, sign into a whitelisted Google test account, and approve Calendar access. Confirm the callback returns `"connected": true, "syncEnabled": false`.

4. **Check status:**
   ```cmd
   curl -X GET "http://localhost:8080/api/calendar/status" -H "Authorization: Bearer <YOUR_JWT>"
   ```

5. **Turn Google Calendar sync ON:**
   ```cmd
   curl -X PUT "http://localhost:8080/api/calendar/toggle" -H "Content-Type: application/json" -H "Authorization: Bearer <YOUR_JWT>" -d "{\"enabled\":true}"
   ```

6. **Create a task and verify the event appears on `expectedResponseDate`:**
   ```cmd
   curl -X POST "http://localhost:8080/api/items" -H "Content-Type: application/json" -H "Authorization: Bearer <YOUR_JWT>" -d "{\"title\":\"Follow up with advisor\",\"waitingOn\":\"Academic Advising\",\"startDate\":\"2026-12-03\",\"expectedResponseDate\":\"2026-12-10\",\"status\":0,\"priority\":1,\"notes\":\"Asked about graduation audit\"}"
   ```

7. **Update the task and verify the same Calendar event updates in place:**
   ```cmd
   curl -X PUT "http://localhost:8080/api/items/<TASK_ID>" -H "Content-Type: application/json" -H "Authorization: Bearer <YOUR_JWT>" -d "{\"title\":\"Follow up with advisor (Updated)\",\"waitingOn\":\"Academic Advising\",\"startDate\":\"2026-12-03\",\"expectedResponseDate\":\"2026-12-12\",\"status\":1,\"priority\":2,\"notes\":\"Moved expected response to Dec 12\"}"
   ```

8. **Backfill existing tasks (optional):**
   ```cmd
   curl -X POST "http://localhost:8080/api/calendar/sync-all" -H "Authorization: Bearer <YOUR_JWT>"
   ```

9. **Disconnect Google account (optional):**
   ```cmd
   curl -X DELETE "http://localhost:8080/api/calendar/disconnect" -H "Authorization: Bearer <YOUR_JWT>"
   ```