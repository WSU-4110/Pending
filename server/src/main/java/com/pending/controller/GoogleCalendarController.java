package com.pending.controller;

import com.pending.dto.GoogleCalendarConnectRequest;
import com.pending.dto.GoogleCalendarStatusResponse;
import com.pending.dto.GoogleCalendarToggleRequest;
import com.pending.service.GoogleCalendarService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.util.HtmlUtils;

import java.util.Map;

@Controller
@RequestMapping("/api/calendar")
public class GoogleCalendarController {

    private final GoogleCalendarService googleCalendarService;

    public GoogleCalendarController(GoogleCalendarService googleCalendarService) {
        this.googleCalendarService = googleCalendarService;
    }

    @GetMapping("/auth-url")
    public ResponseEntity<Map<String, String>> getAuthURL(@AuthenticationPrincipal Long userId) {
        if(userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        String url = googleCalendarService.buildAuthorizationURL(userId);
        return ResponseEntity.ok(Map.of("authUrl", url));
    }

    @GetMapping(value = "/callback", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> handleCallback(
            @RequestParam(value = "code", required = false) String code,
            @RequestParam(value = "state", required = false) String state,
            @RequestParam(value = "error", required = false) String error) {

        if (error != null || code == null || state == null) {
            String deepLink = "pending://calendar-callback?status=cancelled";
            String html = """
                <!DOCTYPE html>
                <html><head><meta charset="utf-8"><title>Google Calendar</title></head>
                <body style="font-family:sans-serif;text-align:center;padding:40px;">
                  <h2>Connection Cancelled</h2>
                  <p>Returning to Pending...</p>
                  <p><a href="%s">Return to Pending</a></p>
                  <script>window.location.href = "%s";</script>
                </body></html>
                """.formatted(deepLink, deepLink);
            return ResponseEntity.ok(html);
        }

        GoogleCalendarStatusResponse status = googleCalendarService.handleOAuthCallback(code, state);
        String safeEmail = HtmlUtils.htmlEscape(status.googleEmail() != null ? status.googleEmail() : "");
        String deepLink = "pending://calendar-callback?status=success";

        String html = """
            <!DOCTYPE html>
            <html><head><meta charset="utf-8"><title>Google Calendar Connected</title></head>
            <body style="font-family:sans-serif;text-align:center;padding:40px;">
              <h2>Google Calendar Connected</h2>
              <p>Linked account: <strong>%s</strong></p>
              <p>Returning to Pending...</p>
              <p><a href="%s">Return to Pending</a></p>
              <script>window.location.href = "%s";</script>
            </body></html>
            """.formatted(safeEmail, deepLink, deepLink);

        return ResponseEntity.ok(html);
    }

    @PostMapping("/connect")
    public ResponseEntity<GoogleCalendarStatusResponse> connectAccount(
            @Valid @RequestBody GoogleCalendarConnectRequest request,
            @AuthenticationPrincipal Long userId) {
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        GoogleCalendarStatusResponse status = googleCalendarService.linkGoogleAccount(userId, request.authCode(), request.redirectURI());
        return ResponseEntity.ok(status);
    }

    @GetMapping("/status")
    public ResponseEntity<GoogleCalendarStatusResponse> getStatus(@AuthenticationPrincipal Long userId) {
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        return ResponseEntity.ok(googleCalendarService.getStatus(userId));
    }

    @PutMapping("/toggle")
    public ResponseEntity<GoogleCalendarStatusResponse> toggleSync(
            @Valid @RequestBody GoogleCalendarToggleRequest request,
            @AuthenticationPrincipal Long userId) {
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        return ResponseEntity.ok(googleCalendarService.setSyncEnabled(userId, request.enabled()));
    }

    @PostMapping("/sync-all")
    public ResponseEntity<Map<String, Integer>> syncAllTasks(@AuthenticationPrincipal Long userId) {
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        int synced = googleCalendarService.syncAllActiveTasks(userId);
        return ResponseEntity.ok(Map.of("syncedTasks", synced));
    }

    @DeleteMapping("/disconnect")
    public ResponseEntity<String> disconnect(@AuthenticationPrincipal Long userId) {
        if (userId == null) {
           return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("User not authenticated.");
        }
        googleCalendarService.disconnectGoogleAccount(userId);
        return ResponseEntity.ok("Google Calendar disconnected.");
    }
}
