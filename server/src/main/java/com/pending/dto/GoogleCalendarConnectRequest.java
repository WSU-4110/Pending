package com.pending.dto;

import jakarta.validation.constraints.NotBlank;

public record GoogleCalendarConnectRequest(
    @NotBlank(message = "Authorization code is required")
    String authCode,

    String redirectURI
) { }
