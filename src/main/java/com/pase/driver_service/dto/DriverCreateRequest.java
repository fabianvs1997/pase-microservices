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
@Schema(description = "Datos necesarios para registrar un conductor")
public record DriverCreateRequest(
        @Schema(example = "Carlos Gómez")
        @NotBlank @Size(max = 150) String name,
        @Schema(example = "LIC-123456", description = "De 5 a 30 caracteres: letras, dígitos y guiones")
        @NotBlank
        @Pattern(regexp = "^[A-Za-z0-9-]{5,30}$",
                message = "debe tener entre 5 y 30 caracteres: letras, dígitos o guiones")
        String licenseNumber,
        @Schema(description = "Si se omite, se toma true") Boolean active) {
}
