package com.pase.order_service.entity;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tabla completa de transiciones de {@link OrderStatus}: las 16 combinaciones origen → destino.
 */
class OrderStatusTest {

    @ParameterizedTest(name = "{0} -> {1} = {2}")
    @CsvSource({
            "CREATED,    CREATED,    false",
            "CREATED,    IN_TRANSIT, true",
            "CREATED,    DELIVERED,  false",
            "CREATED,    CANCELLED,  true",
            "IN_TRANSIT, CREATED,    false",
            "IN_TRANSIT, IN_TRANSIT, false",
            "IN_TRANSIT, DELIVERED,  true",
            "IN_TRANSIT, CANCELLED,  true",
            "DELIVERED,  CREATED,    false",
            "DELIVERED,  IN_TRANSIT, false",
            "DELIVERED,  DELIVERED,  false",
            "DELIVERED,  CANCELLED,  false",
            "CANCELLED,  CREATED,    false",
            "CANCELLED,  IN_TRANSIT, false",
            "CANCELLED,  DELIVERED,  false",
            "CANCELLED,  CANCELLED,  false"
    })
    void canTransitionTo(OrderStatus from, OrderStatus to, boolean expected) {
        assertThat(from.canTransitionTo(to)).isEqualTo(expected);
    }
}
