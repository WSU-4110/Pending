package com.pending.dto;

import jakarta.validation.constraints.NotNull;

public record GoogleCalendarToggleRequest(
    @NotNull
    Boolean enabled
) { }
