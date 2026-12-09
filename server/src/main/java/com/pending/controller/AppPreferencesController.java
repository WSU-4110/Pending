package com.pending.controller;

import com.pending.dto.AppPreferencesRequest;
import com.pending.model.AppPreferences;
import com.pending.repository.AppPreferencesRepository;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/preferences/app")
public class AppPreferencesController {

    private final AppPreferencesRepository appPreferencesRepository;

    public AppPreferencesController(AppPreferencesRepository appPreferencesRepository) {
        this.appPreferencesRepository = appPreferencesRepository;
    }

    @GetMapping
    public ResponseEntity<AppPreferences> getAppPreferences(@AuthenticationPrincipal Long userId) {
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        AppPreferences prefs = appPreferencesRepository.findById(userId)
                .orElseGet(() -> {
                    try {
                        return appPreferencesRepository.save(new AppPreferences(userId));
                    } catch (org.springframework.dao.DataIntegrityViolationException e) {
                        return appPreferencesRepository.findById(userId).orElseThrow(() -> e);
                    }
                });

        return ResponseEntity.ok(prefs);
    }

    @PutMapping
    public ResponseEntity<AppPreferences> updateAppPreferences(
            @Valid @RequestBody AppPreferencesRequest request,
            @AuthenticationPrincipal Long userId) {
        if(userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        AppPreferences prefs = appPreferencesRepository.findById(userId)
                .orElseGet(() -> new AppPreferences(userId));

        prefs.setTheme(request.theme());
        prefs.setNotificationEnabled(request.notificationEnabled());
        prefs.setSound(request.sound());
        prefs.setVibration(request.vibration());
        prefs.setEmailNotifications(request.emailNotifications());

        AppPreferences saved = appPreferencesRepository.save(prefs);
        return ResponseEntity.ok(saved);
    }
}
