package com.pending.dto;

public record AdminLoginResponse(
    String token,
    String username
) { }
