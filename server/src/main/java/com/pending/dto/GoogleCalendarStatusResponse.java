package com.pending.dto;

public record GoogleCalendarStatusResponse(
    boolean connected,
    boolean syncEnabled,
    String googleEmail
) { }
