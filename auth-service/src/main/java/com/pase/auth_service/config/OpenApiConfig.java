package com.pase.auth_service.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI metadata. Every operation requires the {@code bearerAuth} scheme unless it opts out
 * (register and login do). Swagger UI: {@code /swagger-ui.html}; spec: {@code /v3/api-docs}.
 */
@Configuration
@OpenAPIDefinition(
        info = @Info(
                title = "Auth Service",
                version = "1.0.0",
                description = """
                        Register users and issue JWT access tokens.

                        **How to authenticate:** call `POST /api/v1/auth/register`, then `POST /api/v1/auth/login`,
                        copy `accessToken` and click **Authorize**.

                        Errors use RFC 9457 `application/problem+json` with a stable `code` and a `traceId`
                        that matches the `X-Request-Id` response header and the server logs."""),
        security = @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH))
@SecurityScheme(
        name = OpenApiConfig.BEARER_AUTH,
        type = SecuritySchemeType.HTTP,
        scheme = "bearer",
        bearerFormat = "JWT")
public class OpenApiConfig {

    public static final String BEARER_AUTH = "bearerAuth";
}
