package com.pase.order_service.config;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Dónde está driver-service. Viene de {@code DRIVER_SERVICE_URL} (por defecto {@code http://localhost:8102});
 * cuando exista Eureka se cambiará por descubrimiento.
 *
 * @param url URL base de driver-service, sin barra final
 */
@Validated
@ConfigurationProperties(prefix = "app.driver-service")
public record DriverServiceProperties(@NotBlank String url) {
}
