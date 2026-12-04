package com.pase.attachment_service.config;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Dónde está order-service. Viene de {@code ORDER_SERVICE_URL} (por defecto {@code http://localhost:8103});
 * cuando exista Eureka se cambiará por descubrimiento.
 *
 * @param url URL base de order-service, sin barra final
 */
@Validated
@ConfigurationProperties(prefix = "app.order-service")
public record OrderServiceProperties(@NotBlank String url) {
}
