package com.pending.controller;

import com.pending.dto.GoogleCalendarConnectRequest;
import com.pending.dto.GoogleCalendarStatusResponse;
import com.pending.dto.GoogleCalendarToggleRequest;
import com.pending.service.GoogleCalendarService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;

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

    @GetMapping("/callback")
    public ResponseEntity<GoogleCalendarStatusResponse> handleCallback(
            @RequestParam("code") String code,
            @RequestParam("state") String state) {
        GoogleCalendarStatusResponse status = googleCalendarService.handleOAuthCallback(code, state);
        return ResponseEntity.ok(status);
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
