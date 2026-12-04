package com.pase.driver_service.config;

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
 * Swagger. El propio servicio valida el JWT (HS256, secreto compartido con el monolito y auth-service);
 * el gateway no valida nada.
 */
@Configuration
@OpenAPIDefinition(
        info = @Info(
                title = "Servicio de conductores",
                version = "1.0.0",
                description = """
                        Registra conductores y lista los disponibles para asignarles pedidos.

                        **Cómo autenticarse:** obtén un token de auth-service (por ahora, `POST /api/v1/auth/login`
                        del monolito, que usa el mismo `JWT_SECRET`), copia el `accessToken` y pulsa **Authorize**.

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
