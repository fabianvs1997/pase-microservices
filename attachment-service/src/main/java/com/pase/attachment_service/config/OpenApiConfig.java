package com.pase.attachment_service.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import org.springframework.context.annotation.Configuration;

/**
 * Metadatos de OpenAPI. Swagger UI: {@code /swagger-ui.html}; especificación: {@code /v3/api-docs}.
 *
 * <p>Todas las operaciones requieren el esquema {@code bearerAuth}, que activa el botón Authorize de
 * Swagger. El propio servicio valida el JWT (HS256, secreto compartido con auth-service).
 */
@Configuration
@OpenAPIDefinition(
        info = @Info(
                title = "Servicio de adjuntos",
                version = "1.0.0",
                description = """
                        Sube, lista y descarga los archivos (PDF, PNG y JPEG) adjuntos a las órdenes de transporte de order-service.

                        **Cómo autenticarse:** obtén un token de auth-service (que firma con el mismo `JWT_SECRET`), copia el `accessToken` y pulsa **Authorize**.

                        Los errores siguen RFC 9457 (`application/problem+json`) con un `code` estable y un `traceId`
                        que coincide con la cabecera `X-Request-Id` de la respuesta y con los logs del servidor."""),
        security = @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH))
@SecurityScheme(
        name = OpenApiConfig.BEARER_AUTH,
        type = SecuritySchemeType.HTTP,
        scheme = "bearer",
        bearerFormat = "JWT")
public class OpenApiConfig {

    /** Nombre del esquema de seguridad Bearer en la especificación OpenAPI. */
    public static final String BEARER_AUTH = "bearerAuth";
}
