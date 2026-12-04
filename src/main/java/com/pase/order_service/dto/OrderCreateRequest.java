package com.pase.order_service.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Datos de entrada para crear una orden. La orden nace en {@code CREATED} y sin conductor.
 *
 * @param origin      dirección de origen (obligatoria, máximo 200 caracteres)
 * @param destination dirección de destino (obligatoria, máximo 200 caracteres)
 */
@Schema(description = "Datos necesarios para crear una orden de transporte")
public record OrderCreateRequest(
        @Schema(example = "Av. Reforma 222, CDMX")
        @NotBlank @Size(max = 200) String origin,
        @Schema(example = "Blvd. 5 de Mayo 10, Puebla")
        @NotBlank @Size(max = 200) String destination) {
}
