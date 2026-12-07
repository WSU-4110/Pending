package com.pending.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record AppPreferencesRequest(
    @NotNull(message = "Theme is required")
    @Pattern(regexp = "^(LIGHT|DARK)$", message = "Theme must be either LIGHT or DARK")
    String theme,

    @NotNull(message = "notificationEnabled is required")
    Boolean notificationEnabled,

    @NotNull(message = "sound is required")
    Boolean sound,

    @NotNull(message = "vibration is required")
    Boolean vibration,

    @NotNull(message = "emailNotifications is required")
    Boolean emailNotifications
) {}
