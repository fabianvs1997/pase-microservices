package com.pase.order_service.dto;

import com.pase.order_service.entity.OrderStatus;

import java.time.Instant;

/**
 * Filtros opcionales del listado de órdenes; los que vienen a {@code null} no filtran.
 *
 * @param status      estado exacto
 * @param origin      texto que debe contener el origen, sin distinguir mayúsculas de minúsculas
 * @param destination texto que debe contener el destino, sin distinguir mayúsculas de minúsculas
 * @param from        fecha de creación mínima, incluida (ISO-8601)
 * @param to          fecha de creación máxima, incluida (ISO-8601)
 */
public record OrderFilter(OrderStatus status, String origin, String destination, Instant from, Instant to) {
}
