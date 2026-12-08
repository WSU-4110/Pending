package com.pending.service;

import com.pending.dto.GoogleCalendarStatusResponse;
import com.pending.model.GoogleCalendarIntegration;
import com.pending.model.PendingItem;
import com.pending.repository.GoogleCalendarIntegrationRepository;
import com.pending.repository.PendingItemRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class GoogleCalendarService {
    private static final String GOOGLE_AUTH_URL = "https://accounts.google.com/o/oauth2/v2/auth";
    private static final String GOOGLE_TOKEN_URL = "https://oauth2.googleapis.com/token";
    private static final String GOOGLE_USERINFO_URL = "https://www.googleapis.com/oauth2/v2/userinfo";
    private static final String GOOGLE_CALENDAR_BASE_URL = "https://www.googleapis.com/calendar/v3/calendars/";
    private static final String OAUTH_SCOPES = "openid email https://www.googleapis.com/auth/calendar.events";

    private final GoogleCalendarIntegrationRepository integrationRepository;
    private final PendingItemRepository pendingItemRepository;
    private final TokenEncryptionService encryptionService;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    private final String clientId;
    private final String clientSecret;
    private final String defaultRedirectURI;

    public GoogleCalendarService(
            GoogleCalendarIntegrationRepository integrationRepository,
            PendingItemRepository pendingItemRepository,
            TokenEncryptionService encryptionService,
            ObjectMapper objectMapper,
            @Value("${google.oauth.client-id}") String clientId,
            @Value("${google.oauth.client-secret}") String clientSecret,
            @Value("${google.oauth.redirect-uri}") String defaultRedirectURI) {
        this.integrationRepository = integrationRepository;
        this.pendingItemRepository = pendingItemRepository;
        this.encryptionService = encryptionService;
        this.objectMapper = objectMapper;
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.defaultRedirectURI = defaultRedirectURI;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    public String buildAuthorizationURL(Long userId) {
        String state = encryptionService.signState(userId);
        return GOOGLE_AUTH_URL
                + "?client_id=" + encode(clientId)
                + "&redirect_uri=" + encode(defaultRedirectURI)
                + "&response_type=code"
                + "&scope=" + encode(OAUTH_SCOPES)
                + "&access_type=offline"
                + "&prompt=" + encode("select_account consent")
                + "&state=" + encode(state);
    }

    public GoogleCalendarStatusResponse handleOAuthCallback(String code, String state) {
        Long userId;
        try {
            userId = encryptionService.verifyAndExtractUserId(state);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
        return linkGoogleAccount(userId, code, defaultRedirectURI);
    }

    public GoogleCalendarStatusResponse linkGoogleAccount(Long userId, String authCode, String redirectURI) {
        String effectiveRedirectURI = (redirectURI != null) ? redirectURI : "";
        JsonNode tokenJson = exchangeAuthCodeForTokens(authCode, effectiveRedirectURI);

        String accessToken = tokenJson.path("access_token").asString(null);
        String refreshToken = tokenJson.path("refresh_token").asString(null);
        long expiresIn = tokenJson.path("expires_in").asLong(3600);

        if(accessToken == null || accessToken.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Google did not return an access token.");
        }

        JsonNode userInfo = fetchGoogleUserInfo(accessToken);
        String googleAccountId = userInfo.path("id").asString(null);
        String googleEmail = userInfo.path("email").asString(null);

        if(googleAccountId == null || googleEmail == null) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Unable to read Google account profile.");
        }

        Optional<GoogleCalendarIntegration> existingOpt = integrationRepository.findById(userId);
        GoogleCalendarIntegration integration = existingOpt.orElseGet(GoogleCalendarIntegration::new);

        String encryptedRefreshToken;
        if(refreshToken != null && !refreshToken.isBlank()) {
            encryptedRefreshToken = encryptionService.encrypt(refreshToken);
        } else if (existingOpt.isPresent() && googleAccountId.equals(existingOpt.get().getGoogleAccountId())) {
            encryptedRefreshToken = existingOpt.get().getRefreshTokenEncrypted();
        }else {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Google did not return a refresh token. Ensure offline access and consent were requested."
            );
        }

        OffsetDateTime now = OffsetDateTime.now();
        integration.setUserId(userId);
        integration.setGoogleAccountId(googleAccountId);
        integration.setGoogleEmail(googleEmail);
        integration.setAccessTokenEncrypted(encryptionService.encrypt(accessToken));
        integration.setRefreshTokenEncrypted(encryptedRefreshToken);
        integration.setTokenExpiresAt(now.plusSeconds(expiresIn));
        if(integration.getCalendarId() == null) {
            integration.setCalendarId("primary");
        }
        if(existingOpt.isEmpty()) {
            integration.setSyncEnabled(false);
            integration.setCreatedAt(now);
        }

        integration.setUpdatedAt(now);

        integrationRepository.save(integration);

        return new GoogleCalendarStatusResponse(true, integration.isSyncEnabled(), integration.getGoogleEmail());
    }

    public GoogleCalendarStatusResponse getStatus(Long userId) {
        return integrationRepository.findById(userId)
                .map(i -> new GoogleCalendarStatusResponse(true, i.isSyncEnabled(), i.getGoogleEmail()))
                .orElseGet(() -> new GoogleCalendarStatusResponse(false, false, null));
    }

    public GoogleCalendarStatusResponse setSyncEnabled(Long userId, boolean enabled) {
        GoogleCalendarIntegration integration = integrationRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Please sign in with Google before enabling calendar sync."
                ));

        integration.setSyncEnabled(enabled);
        integration.setUpdatedAt(OffsetDateTime.now());
        integrationRepository.save(integration);

        return new GoogleCalendarStatusResponse(true, integration.isSyncEnabled(), integration.getGoogleEmail());
    }

    public void disconnectGoogleAccount(Long userId) {
        integrationRepository.findById(userId).ifPresent(integration -> {
            List<PendingItem> tasks =
                    pendingItemRepository.findByOwnerIdAndDeletedAtIsNull(userId);

            String accessToken = null;

            for (PendingItem task : tasks) {
                String eventId = task.getGoogleCalendarEventId();
                if (eventId == null) {
                    continue;
                }

                if (!eventId.isBlank()) {
                    if (accessToken == null) {
                        accessToken = getValidAccessToken(integration);
                    }

                    deleteCalendarEventForDisconnect(
                            accessToken, integration.getCalendarId(), eventId
                    );
                }

                // Clear the ID only after the Google deletion succeeds.
                pendingItemRepository.updateGoogleCalendarEventId(
                        task.getId(), null
                );
            }

            // Do not unlink if any Google deletion failed.
            integrationRepository.deleteById(userId);
        });
    }

    @Async
    public void syncTaskAsync(Long taskId, Long userId) {
        try {
            syncTask(taskId, userId);
        } catch (Exception e) {
            System.err.println("[GoogleCalendar] Async sync failed for taskId=" + taskId + ": " + e.getMessage());
        }
    }

    @Async
    public void deleteTaskEventAsync(Long taskId, Long userId) {
        try {
            Optional<GoogleCalendarIntegration> integrationOpt = integrationRepository.findById(userId);
            if(integrationOpt.isEmpty() || !integrationOpt.get().isSyncEnabled()) {
                return;
            }
            Optional<PendingItem> taskOpt = pendingItemRepository.findById(taskId);
            if(taskOpt.isEmpty() || taskOpt.get().getGoogleCalendarEventId() == null) {
                return;
            }
            GoogleCalendarIntegration integration = integrationOpt.get();
            String accessToken = getValidAccessToken(integration);
            deleteCalendarEvent(accessToken, integration.getCalendarId(), taskOpt.get().getGoogleCalendarEventId());
            pendingItemRepository.updateGoogleCalendarEventId(taskId, null);
        } catch (Exception e) {
            System.err.println("[GoogleCalendar] Async delete failed for taskId=" + taskId + ": " + e.getMessage());
        }
    }

    public int syncAllActiveTasks(Long userId) {
        GoogleCalendarIntegration integration = integrationRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "No Google account linked."
                ));

        if(!integration.isSyncEnabled()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Google Calendar sync is currently disabled."
            );
        }

        List<PendingItem> activeTasks = pendingItemRepository.findByOwnerIdAndDeletedAtIsNull(userId);
        int syncedCount = 0;
        for(PendingItem task : activeTasks) {
            if(task.getExpectedResponseDate() != null) {
                syncTask(task.getId(), userId);
                syncedCount++;
            }
        }
        return syncedCount;
    }

    public void syncTask(Long taskId, Long userId) {
        Optional<GoogleCalendarIntegration> integrationOpt = integrationRepository.findById(userId);
        if(integrationOpt.isEmpty() || !integrationOpt.get().isSyncEnabled()) {
            return;
        }

        Optional<PendingItem> taskOpt = pendingItemRepository.findById(taskId);
        if(taskOpt.isEmpty()) {
            return;
        }

        PendingItem task = taskOpt.get();
        if(!userId.equals(task.getOwnerId())) {
            return;
        }

        GoogleCalendarIntegration integration = integrationOpt.get();
        String accessToken = getValidAccessToken(integration);
        String calendarId = integration.getCalendarId();

        if(task.getDeletedAt() != null || task.getExpectedResponseDate() == null) {
            if(task.getGoogleCalendarEventId() != null) {
                deleteCalendarEvent(accessToken, calendarId, task.getGoogleCalendarEventId());
                pendingItemRepository.updateGoogleCalendarEventId(task.getId(), null);
            }
            return;
        }

        Map<String, Object> eventPayload = buildCalendarEventPayload(task);

        if(task.getGoogleCalendarEventId() == null || task.getGoogleCalendarEventId().isBlank()) {
            String createdEventId = createCalendarEvent(accessToken, calendarId, eventPayload);
            if(createdEventId != null) {
                pendingItemRepository.updateGoogleCalendarEventId(task.getId(), createdEventId);
            }
        } else {
            String updatedEventId = updateCalendarEvent(accessToken, calendarId, task.getGoogleCalendarEventId(), eventPayload);
            if(updatedEventId == null) {
                String recreatedId = createCalendarEvent(accessToken, calendarId, eventPayload);
                if(recreatedId != null) {
                    pendingItemRepository.updateGoogleCalendarEventId(task.getId(), recreatedId);
                }
            }
        }
    }

    private Map<String, Object> buildCalendarEventPayload(PendingItem task) {
        LocalDate expectedDate = task.getExpectedResponseDate();
        boolean isResolved = (task.getStatus() != null && task.getStatus() == 3) || task.getResolvedAt() != null;

        String summary = (isResolved ? "[Resolved] " : "") + task.getTitle();

        StringBuilder desc = new StringBuilder();
        if(task.getWaitingOn() != null && !task.getWaitingOn().isBlank()) {
            desc.append("Waiting On: ").append(task.getWaitingOn()).append("\n");
        }
        if(task.getCategory() != null && !task.getCategory().toString().isBlank()) {
            desc.append("Category: ").append(task.getCategory().toString()).append("\n");
        }
        desc.append("Status: ").append(formatStatus(task.getStatus())).append("\n");
        desc.append("Priority: ").append(formatPriority(task.getPriority())).append("\n");
        if(task.getStartDate() != null) {
            desc.append("Start Date: ").append(task.getStartDate()).append("\n");
        }
        desc.append("Expected Response Date: ").append(expectedDate).append("\n");
        if(task.getNotes() != null && !task.getNotes().isBlank()) {
            desc.append("\nNotes:\n").append(task.getNotes());
        }

        Map<String, String> start = Map.of("date", expectedDate.toString());
        Map<String, String> end = Map.of("date", expectedDate.plusDays(1).toString());

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("summary", summary);
        payload.put("description", desc.toString().trim());
        payload.put("start", start);
        payload.put("end", end);
        return payload;
    }

    private String formatStatus(Integer status) {
        if(status == null) {
            return "Pending";
        }
        return switch(status) {
            case 0 -> "Pending";
            case 1 -> "In Progress";
            case 2 -> "Follow-Up Needed";
            case 3 -> "Resolved";
            default -> "Status " + status;
        };
    }

    private String formatPriority(Integer priority) {
        if(priority == null) {
            return "Low";
        }
        return switch(priority) {
            case 0 -> "Low";
            case 1 -> "Medium";
            case 2 -> "High";
            default -> "Priority " + priority;
        };
    }

    private JsonNode exchangeAuthCodeForTokens(String authCode, String redirectURI) {
        String form = "code=" + encode(authCode)
                + "&client_id=" + encode(clientId)
                + "&client_secret=" + encode(clientSecret)
                + "&redirect_uri=" + encode(redirectURI)
                + "&grant_type=authorization_code";

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(GOOGLE_TOKEN_URL))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(form))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Google token exchange failed: " + response.body()
                );
            }
            return objectMapper.readTree(response.body());
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Error communicating with Google OAuth", e);
        }
    }

    private JsonNode fetchGoogleUserInfo(String accessToken) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(GOOGLE_USERINFO_URL))
                    .header("Authorization", "Bearer " + accessToken)
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Failed to fetch Google user profile.");
            }
            return objectMapper.readTree(response.body());
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Error fetching Google user info", e);
        }
    }

    private String getValidAccessToken(GoogleCalendarIntegration integration) {
        OffsetDateTime bufferTime = OffsetDateTime.now().plusSeconds(2);
        if(integration.getTokenExpiresAt() != null && integration.getTokenExpiresAt().isAfter(bufferTime)) {
            return encryptionService.decrypt(integration.getAccessTokenEncrypted());
        }

        String refreshToken = encryptionService.decrypt(integration.getRefreshTokenEncrypted());
        String form = "refresh_token=" + encode(refreshToken)
                + "&client_id=" + encode(clientId)
                + "&client_secret=" + encode(clientSecret)
                + "&grant_type=refresh_token";

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(GOOGLE_TOKEN_URL))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(form))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                if(response.body() != null && response.body().contains("invalid_grant")) {
                    integration.setSyncEnabled(false);
                    integration.setUpdatedAt(OffsetDateTime.now());
                    integrationRepository.save(integration);
                }
                throw new IllegalStateException("Google token refresh failed: " + response.body());
            }

            JsonNode json = objectMapper.readTree(response.body());
            String newAccessToken = json.path("access_token").asString(null);
            if(newAccessToken == null || newAccessToken.isBlank()) {
                throw new IllegalStateException("Google token refresh did not return an access token.");
            }
            long expiresIn = json.path("expires_in").asLong(3600);

            integration.setAccessTokenEncrypted(encryptionService.encrypt(newAccessToken));
            integration.setTokenExpiresAt(OffsetDateTime.now().plusMinutes(expiresIn));
            integration.setUpdatedAt(OffsetDateTime.now());
            integrationRepository.save(integration);

            return newAccessToken;

        } catch (Exception e) {
            throw new IllegalStateException("Unable to refresh Google access token", e);
        }
    }

    private String createCalendarEvent(String accessToken, String calendarId, Map<String, Object> payload) {
        try {
            String url = GOOGLE_CALENDAR_BASE_URL + encode(calendarId) + "/events";
            String body = objectMapper.writeValueAsString(payload);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("Authorization", "Bearer " + accessToken)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if(response.statusCode() >= 200 && response.statusCode() < 300) {
                return objectMapper.readTree(response.body()).path("id").asString(null);
            }
            System.err.println("[GoogleCalendar] Create event failed (" + response.statusCode() + "): " + response.body());
            return null;
        } catch (Exception e) {
            throw new IllegalStateException("Error creating Google Calendar event", e);
        }
    }

    private String updateCalendarEvent(String accessToken, String calendarId, String eventId, Map<String, Object> payload) {
        try {
            String url = GOOGLE_CALENDAR_BASE_URL + encode(calendarId) + "/events/" + encode(eventId);
            String body = objectMapper.writeValueAsString(payload);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("Authorization", "Bearer " + accessToken)
                    .header("Content-Type", "application/json")
                    .PUT(HttpRequest.BodyPublishers.ofString(body))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                return objectMapper.readTree(response.body()).path("id").asString(eventId);
            }
            if (response.statusCode() == 404 || response.statusCode() == 410) {
                return null;
            }
            System.err.println("[GoogleCalendar] Update event failed (" + response.statusCode() + "): " + response.body());
            return eventId;
        } catch (Exception e) {
            throw new IllegalStateException("Error updating Google Calendar event", e);
        }
    }

    private void deleteCalendarEventForDisconnect(
            String accessToken, String calendarId, String eventId) {
        try {
            int status = sendCalendarEventDeletion(accessToken, calendarId, eventId).statusCode();
            if ((status < 200 || status >= 300)
                    && status != 404 && status != 410) {
                throw new IllegalStateException(
                        "Google Calendar deletion failed (HTTP " + status + ")"
                );
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Calendar deletion interrupted", e);
        } catch (IOException e) {
            throw new IllegalStateException("Calendar deletion failed", e);
        }
    }

    private void deleteCalendarEvent(String accessToken, String calendarId, String eventId) {
        try {
            HttpResponse<String> response = sendCalendarEventDeletion(accessToken, calendarId, eventId);
            if(response.statusCode() >= 300 && response.statusCode() != 404 && response.statusCode() != 410) {
                System.err.println("[GoogleCalendar] Delete event failed (" + response.statusCode() + "): " + response.body());
            }
        } catch (Exception e) {
            System.err.println("[GoogleCalendar] Error deleting event " + eventId + ": " + e.getMessage());
        }
    }

    private HttpResponse<String> sendCalendarEventDeletion(
            String accessToken, String calendarId, String eventId) throws IOException, InterruptedException {
        String url = GOOGLE_CALENDAR_BASE_URL + encode(calendarId) + "/events/" + encode(eventId);
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("Authorization", "Bearer " + accessToken)
                .DELETE()
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
