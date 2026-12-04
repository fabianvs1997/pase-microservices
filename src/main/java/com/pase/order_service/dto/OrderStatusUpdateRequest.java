package com.pase.order_service.dto;

import com.pase.order_service.entity.OrderStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/**
 * Nuevo estado para una orden. Si la transición no está permitida desde el estado actual, se responde 409.
 *
 * @param status estado de destino (obligatorio)
 */
@Schema(description = "Cambio de estado de una orden")
public record OrderStatusUpdateRequest(
        @Schema(example = "IN_TRANSIT")
        @NotNull OrderStatus status) {
}
