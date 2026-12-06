# Pending Admin Panel

Dedicated web-based administration panel served directly by the Spring Boot backend at `/admin` and `/admin/users`. It provides live system telemetry and non-sensitive user management while remaining completely isolated from regular Android user authentication.

---

## 1. Overview & Architecture

* **Static Web Frontend:** Plain HTML, CSS, and JavaScript files served from `server/src/main/resources/static/admin/` via Spring Boot's embedded Tomcat server (no Node.js, Thymeleaf, or separate frontend server required).
* **Clean URL Routing:** `AdminPageController` forwards `/admin` (and `/admin/`) to `/admin/index.html` and `/admin/users` to `/admin/users.html`.
* **Isolated Admin Auth:** Admin sessions use dedicated environment-backed credentials, an 8-hour signed JWT carrying `"role": "ADMIN"`, and the `X-Admin-Token` request header. Regular Android user `Authorization: Bearer` tokens cannot access `/api/admin/**`.
* **No Sensitive User Data Exposed:** `AdminUserResponse` strictly omits `passwordHash`, `verificationCode`, and encrypted Google OAuth tokens.

---

## 2. Environment Variables & Configuration

Admin credentials are configured in `server/src/main/resources/application.properties` using environment variables:

```properties
# Admin Panel Credentials
admin.username=${ADMIN_USERNAME:admin}
admin.password=${ADMIN_PASSWORD:ChangeThisAdminPassword!123}
```

Export strong credentials in your local `server/run-server.sh` (or IDE run configuration) before starting the server:

```bash
export ADMIN_USERNAME="admin"
export ADMIN_PASSWORD="YourStrongAdminPassword!2026"
```

---

## 3. Security Model

* **`AdminTokenService`:** Reuses the server's `jwt.secret` and `jjwt` library to sign and validate 8-hour admin tokens containing the `"role": "ADMIN"` claim.
* **`AdminService.login(...)`:** Verifies `username` and `password` using constant-time byte comparison (`MessageDigest.isEqual`) before issuing an admin token.
* **`AdminAuthFilter`:** Runs only on `/api/admin/**` (excluding `/api/admin/login`), reads `X-Admin-Token`, validates the `"role": "ADMIN"` claim, and grants `ROLE_ADMIN` in Spring Security's `SecurityContextHolder`.
* **`SecurityConfig` Rules:**
  * `/admin` and `/admin/**` — `permitAll()` (serves the static HTML/CSS/JS shell; data requires authentication).
  * `POST /api/admin/login` — `permitAll()`.
  * `/api/admin/**` — `hasRole("ADMIN")`.

---

## 4. Pages & Functionalities

### Home / Dashboard (`/admin`)
Displays live system metrics with a manual **Refresh** button and a client-side ticking uptime clock:
* **Total Users** (plus soft-deleted user count)
* **Verified Users** (with percentage of total users)
* **Total Active Tasks** (excludes soft-deleted tasks; breaks down pending vs. completed)
* **Pending vs. Completed Task Ratio** (numeric ratio, percentages, and visual progress bar)
* **Server Uptime** (sourced from JVM `ManagementFactory.getRuntimeMXBean()`, formatted as `Xd Xh Xm Xs` with start timestamp)
* **Tasks by Category (%)** (percentage breakdown and progress bars across all active tasks, grouping null/blank categories as `Uncategorized`)

### User Lookup & Management (`/admin/users`)
Allows admins to search for any user by email (case-insensitive, including soft-deleted accounts) and view non-sensitive account metrics:
* Account creation date (`createdAt`)
* Last usage time (`MAX(tasks.updated_at)` across all tasks owned by the user)
* Total active task count, completed task count, and pending task count
* Completed / pending task ratio and percentages
* Google Calendar connection status (`connected`, `syncEnabled`) and linked Google email (`google_email`)
* **Soft-Delete Account:** Sets `pending_users.deleted_at = now()`, immediately revoking the user's Android JWTs via `JWTAuthFilter` and queuing permanent deletion after the 10-day `pg_cron` retention window.
* **Reactivate Account:** Clears `pending_users.deleted_at = NULL`, immediately restoring login access before the 10-day purge occurs.

---

## 5. Admin REST API Endpoints

All endpoints except `POST /api/admin/login` require the `X-Admin-Token: <ADMIN_JWT>` header.

### Admin Login
`POST /api/admin/login`

**Request:**
```json
{
  "username": "admin",
  "password": "YourStrongAdminPassword!2026"
}
```

**Response (`200 OK`):**
```json
{
  "token": "eyJhbGciOiJIUzI1NiJ9...",
  "username": "admin"
}
```

---

### Get Dashboard Metrics
`GET /api/admin/dashboard`

**Response (`200 OK`):**
```json
{
  "totalUsers": 42,
  "verifiedUsers": 38,
  "softDeletedUsers": 2,
  "totalTasks": 185,
  "pendingTasks": 110,
  "completedTasks": 75,
  "pendingToCompletedRatio": 1.47,
  "pendingPercentage": 59.46,
  "completedPercentage": 40.54,
  "uptimeMillis": 9432000,
  "uptimeFormatted": "0d 2h 37m 12s",
  "serverStartedAt": "2026-12-06T18:00:00Z",
  "categoryBreakdown": [
    { "category": "Work", "count": 80, "percentage": 43.24 },
    { "category": "Personal", "count": 65, "percentage": 35.14 },
    { "category": "Uncategorized", "count": 40, "percentage": 21.62 }
  ]
}
```

---

### Search User by Email
`GET /api/admin/users/search?email=user@wayne.edu`

**Response (`200 OK`):**
```json
{
  "id": 12,
  "email": "user@wayne.edu",
  "firstName": "Jane",
  "lastName": "Doe",
  "verified": true,
  "createdAt": "2026-11-01T14:22:00Z",
  "deleted": false,
  "deletedAt": null,
  "totalTaskCount": 15,
  "completedTaskCount": 9,
  "pendingTaskCount": 6,
  "completedToPendingRatio": 1.5,
  "completedPercentage": 60.0,
  "pendingPercentage": 40.0,
  "lastTaskUpdatedAt": "2026-12-05T19:10:00Z",
  "googleCalendarConnected": true,
  "googleCalendarEmail": "jane.doe@gmail.com",
  "googleCalendarSyncEnabled": true
}
```

---

### Soft-Delete User Account
`DELETE /api/admin/users/{id}`

Sets `deleted_at = OffsetDateTime.now()` and returns the updated `AdminUserResponse`.

---

### Reactivate Soft-Deleted User Account
`POST /api/admin/users/{id}/reactivate`

Clears `deleted_at = null` and returns the updated `AdminUserResponse`.

---

## 6. Files Added & Modified

**Modified:**
* `server/src/main/resources/application.properties`
* `server/src/main/java/com/pending/config/SecurityConfig.java`
* `server/src/main/java/com/pending/repository/PendingUserRepository.java`
* `server/src/main/java/com/pending/repository/PendingItemRepository.java`

**Added:**
* `server/src/main/java/com/pending/config/AdminAuthFilter.java`
* `server/src/main/java/com/pending/service/AdminTokenService.java`
* `server/src/main/java/com/pending/service/AdminService.java`
* `server/src/main/java/com/pending/controller/AdminController.java`
* `server/src/main/java/com/pending/controller/AdminPageController.java`
* `server/src/main/java/com/pending/dto/AdminLoginRequest.java`
* `server/src/main/java/com/pending/dto/AdminLoginResponse.java`
* `server/src/main/java/com/pending/dto/AdminDashboardResponse.java`
* `server/src/main/java/com/pending/dto/AdminUserResponse.java`
* `server/src/main/resources/static/admin/index.html`
* `server/src/main/resources/static/admin/users.html`
* `server/src/main/resources/static/admin/styles.css`
* `server/src/main/resources/static/admin/admin.js`
* `server/admin.md`