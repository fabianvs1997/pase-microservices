package com.pase.attachment_service.client;

import java.util.UUID;

/**
 * Lo que attachment-service necesita de la respuesta de {@code GET /api/v1/orders/{id}} de order-service.
 * El resto de campos se ignora.
 *
 * @param id       identificador de la orden
 * @param status   estado de la orden, tal como lo devuelve order-service (p. ej. {@code IN_TRANSIT})
 * @param driverId conductor asignado, o {@code null} si la orden aún no tiene; sin conductor no se admiten adjuntos
 */
public record OrderInfo(UUID id, String status, UUID driverId) {
}
