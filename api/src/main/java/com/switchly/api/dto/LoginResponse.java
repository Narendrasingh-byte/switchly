package com.switchly.api.dto;

public record LoginResponse(
        String accessToken,
        String tokenType,
        long expiresIn
) {}