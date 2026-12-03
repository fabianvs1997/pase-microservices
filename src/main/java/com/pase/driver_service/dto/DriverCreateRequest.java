package com.pase.driver_service.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Datos de entrada para registrar un conductor.
 *
 * @param name          nombre completo del conductor (obligatorio, máximo 150 caracteres)
 * @param licenseNumber número de licencia: de 5 a 30 caracteres entre letras, dígitos y guiones
 * @param active        si el conductor está activo; si se omite, se toma {@code true}
 */
@Schema(description = "Data needed to register a driver")
public record DriverCreateRequest(
        @Schema(example = "Carlos Gómez")
        @NotBlank @Size(max = 150) String name,
        @Schema(example = "LIC-123456", description = "5-30 chars: letters, digits and dashes")
        @NotBlank
        @Pattern(regexp = "^[A-Za-z0-9-]{5,30}$",
                message = "must be 5-30 characters: letters, digits or dashes")
        String licenseNumber,
        @Schema(description = "Defaults to true when omitted") Boolean active) {
}
