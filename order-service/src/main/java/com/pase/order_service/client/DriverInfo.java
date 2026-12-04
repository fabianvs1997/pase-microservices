package com.pase.order_service.client;

import java.util.UUID;

/**
 * Lo que order-service necesita de la respuesta de {@code GET /api/v1/drivers/{id}} de driver-service.
 * El resto de campos se ignora.
 *
 * @param id     identificador del conductor
 * @param name   nombre completo, que se guarda en la orden como foto del momento de la asignación
 * @param active {@code false} si el conductor está desactivado y no puede recibir órdenes
 */
public record DriverInfo(UUID id, String name, boolean active) {
}
