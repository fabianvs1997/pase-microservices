package com.pase.auth_service.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Issued access token")
public record AuthResponse(String accessToken, String tokenType, long expiresIn) {

    public static AuthResponse bearer(String token, long expiresInSeconds) {
        return new AuthResponse(token, "Bearer", expiresInSeconds);
    }
}
