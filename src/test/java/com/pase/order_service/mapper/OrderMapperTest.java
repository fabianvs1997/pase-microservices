package com.pase.order_service.mapper;

import com.pase.order_service.dto.OrderCreateRequest;
import com.pase.order_service.dto.OrderResponse;
import com.pase.order_service.entity.Order;
import com.pase.order_service.entity.OrderStatus;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests unitarios de {@link OrderMapper}, sin contexto de Spring.
 */
class OrderMapperTest {

    private final OrderMapper mapper = Mappers.getMapper(OrderMapper.class);

    /** Una orden recién creada desde la petición está en CREATED, sin conductor y sin id. */
    @Test
    void toEntityCreatesOrderInCreatedWithoutDriver() {
        Order order = mapper.toEntity(new OrderCreateRequest("Origen", "Destino"));

        assertThat(order.getOrigin()).isEqualTo("Origen");
        assertThat(order.getDestination()).isEqualTo("Destino");
        assertThat(order.getStatus()).isEqualTo(OrderStatus.CREATED);
        assertThat(order.getDriverId()).isNull();
        assertThat(order.getDriverName()).isNull();
        assertThat(order.getId()).isNull();
    }

    /** La entidad se convierte en el DTO de respuesta con todos sus campos. */
    @Test
    void mapsOrderToResponse() {
        UUID id = UUID.randomUUID();
        UUID driverId = UUID.randomUUID();
        Instant createdAt = Instant.parse("2026-12-01T10:00:00Z");
        Instant updatedAt = Instant.parse("2026-12-01T11:00:00Z");
        Order order = new Order("Origen", "Destino");
        order.setStatus(OrderStatus.IN_TRANSIT);
        order.setDriverId(driverId);
        order.setDriverName("Ana Pérez");
        ReflectionTestUtils.setField(order, "id", id);
        ReflectionTestUtils.setField(order, "createdAt", createdAt);
        ReflectionTestUtils.setField(order, "updatedAt", updatedAt);

        assertThat(mapper.toResponse(order)).isEqualTo(new OrderResponse(
                id, OrderStatus.IN_TRANSIT, "Origen", "Destino", driverId, "Ana Pérez", createdAt, updatedAt));
    }

    /** Una entrada {@code null} produce {@code null}. */
    @Test
    void nullInputsMapToNull() {
        assertThat(mapper.toEntity(null)).isNull();
        assertThat(mapper.toResponse(null)).isNull();
    }
}
