package com.pase.order_service.dto;

import com.pase.order_service.entity.OrderStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.UUID;

/**
 * Representación de una orden que se devuelve al cliente.
 *
 * @param id          identificador único de la orden
 * @param status      estado actual
 * @param origin      dirección de origen
 * @param destination dirección de destino
 * @param driverId    conductor asignado, o {@code null} si no hay
 * @param driverName  nombre del conductor en el momento de la asignación, o {@code null} si no hay
 * @param createdAt   cuándo se creó (UTC)
 * @param updatedAt   cuándo se modificó por última vez (UTC)
 */
@Schema(description = "Una orden de transporte")
public record OrderResponse(
        UUID id,
        OrderStatus status,
        String origin,
        String destination,
        UUID driverId,
        String driverName,
        Instant createdAt,
        Instant updatedAt) {
}
