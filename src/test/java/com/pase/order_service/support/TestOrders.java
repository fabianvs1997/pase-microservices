package com.pase.order_service.support;

import com.pase.order_service.entity.Order;
import com.pase.order_service.entity.OrderStatus;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.UUID;

/**
 * Órdenes "ya persistidas" para tests unitarios: el id y las fechas los pone JPA, así que aquí se rellenan
 * por reflexión.
 */
public final class TestOrders {

    private TestOrders() {
    }

    /** @return una orden con id, fechas y el estado indicado, sin conductor */
    public static Order persisted(UUID id, OrderStatus status) {
        Order order = new Order("Origen", "Destino");
        order.setStatus(status);
        Instant now = Instant.parse("2026-12-01T10:00:00Z");
        ReflectionTestUtils.setField(order, "id", id);
        ReflectionTestUtils.setField(order, "createdAt", now);
        ReflectionTestUtils.setField(order, "updatedAt", now);
        return order;
    }
}
