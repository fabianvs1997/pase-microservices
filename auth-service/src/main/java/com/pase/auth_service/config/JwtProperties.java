package com.pase.auth_service.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * JWT settings. The secret comes from the {@code JWT_SECRET} environment variable;
 * startup fails if it is missing or shorter than 32 characters (256 bits for HS256).
 * The same secret is used by the other services to validate the tokens this service
 * issues, so it must have the same value everywhere.
 */
@Validated
@ConfigurationProperties(prefix = "app.jwt")
public record JwtProperties(
        @NotBlank(message = "JWT_SECRET environment variable is required")
        @Size(min = 32, message = "JWT_SECRET must be at least 32 characters (256 bits)")
        String secret,
        @Positive long expirationMs) {
}
