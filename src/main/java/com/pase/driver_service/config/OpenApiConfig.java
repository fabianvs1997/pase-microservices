package com.pase.driver_service.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import org.springframework.context.annotation.Configuration;

/**
 * Metadatos de OpenAPI. Swagger UI: {@code /swagger-ui.html}; especificación: {@code /v3/api-docs}.
 *
 * <p>No se declara ningún esquema de seguridad: el servicio no tiene autenticación por ahora.
 */
@Configuration
@OpenAPIDefinition(
        info = @Info(
                title = "Servicio de conductores",
                version = "1.0.0",
                description = """
                        Registra conductores y lista los disponibles para asignarles pedidos.

                        Los errores siguen RFC 9457 (`application/problem+json`) con un `code` estable y un `traceId`
                        que coincide con la cabecera `X-Request-Id` de la respuesta y con los logs del servidor."""))
public class OpenApiConfig {
}
