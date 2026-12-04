package com.pase.driver_service.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Configuración del JWT. El secreto llega de la variable de entorno {@code JWT_SECRET}; la aplicación
 * no arranca si falta o si tiene menos de 32 caracteres (256 bits para HS256).
 *
 * <p>Debe ser el MISMO secreto con el que el monolito (y más adelante auth-service) emite los tokens:
 * este servicio solo los valida, nunca los emite.
 *
 * @param secret       secreto compartido para firmar y verificar tokens HS256
 * @param expirationMs duración de los tokens en milisegundos (solo la usa {@code generateToken})
 */
@Validated
@ConfigurationProperties(prefix = "app.jwt")
public record JwtProperties(
        @NotBlank(message = "la variable de entorno JWT_SECRET es obligatoria")
        @Size(min = 32, message = "JWT_SECRET debe tener al menos 32 caracteres (256 bits)")
        String secret,
        @Positive long expirationMs) {
}
