package com.pase.order_service.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/**
 * Conductor a asignar a una orden. Se valida contra driver-service antes de guardarlo.
 *
 * @param driverId id del conductor en driver-service (obligatorio)
 */
@Schema(description = "Conductor a asignar a una orden")
public record AssignDriverRequest(
        @Schema(example = "3f1c2a9e-8b7d-4c6e-9a1b-2d3e4f5a6b7c")
        @NotNull UUID driverId) {
}
