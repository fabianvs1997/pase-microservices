package com.pase.order_service.service;

import com.pase.order_service.client.DriverClient;
import com.pase.order_service.client.DriverInfo;
import com.pase.order_service.dto.AssignDriverRequest;
import com.pase.order_service.dto.OrderResponse;
import com.pase.order_service.entity.Order;
import com.pase.order_service.entity.OrderStatus;
import com.pase.order_service.exception.ConflictException;
import com.pase.order_service.exception.DriverServiceUnavailableException;
import com.pase.order_service.exception.ResourceNotFoundException;
import com.pase.order_service.mapper.OrderMapper;
import com.pase.order_service.repository.OrderRepository;
import com.pase.order_service.support.TestOrders;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mapstruct.factory.Mappers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests unitarios de {@link OrderAssignmentService}: las cinco reglas de asignación, en su orden exacto.
 */
@ExtendWith(MockitoExtension.class)
class OrderAssignmentServiceTest {

    private static final UUID ORDER_ID = UUID.randomUUID();
    private static final UUID DRIVER_ID = UUID.randomUUID();
    private static final AssignDriverRequest REQUEST = new AssignDriverRequest(DRIVER_ID);

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private DriverClient driverClient;

    private OrderAssignmentService service;

    @BeforeEach
    void setUp() {
        service = new OrderAssignmentService(orderRepository, driverClient, Mappers.getMapper(OrderMapper.class));
    }

    /** (1) Orden inexistente: 404 ORDER_NOT_FOUND, sin llamar a driver-service. */
    @Test
    void missingOrderIsNotFoundWithoutCallingDriverService() {
        when(orderRepository.findById(ORDER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.assign(ORDER_ID, REQUEST))
                .isInstanceOf(ResourceNotFoundException.class)
                .extracting("code").isEqualTo("ORDER_NOT_FOUND");
        verifyNoInteractions(driverClient);
    }

    /** (2) Orden fuera de CREATED: 409 ORDER_NOT_ASSIGNABLE, sin llamar a driver-service. */
    @ParameterizedTest
    @EnumSource(value = OrderStatus.class, names = "CREATED", mode = EnumSource.Mode.EXCLUDE)
    void orderNotInCreatedIsNotAssignable(OrderStatus status) {
        when(orderRepository.findById(ORDER_ID)).thenReturn(Optional.of(TestOrders.persisted(ORDER_ID, status)));

        assertThatThrownBy(() -> service.assign(ORDER_ID, REQUEST))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("ORDER_NOT_ASSIGNABLE");
        verifyNoInteractions(driverClient);
    }

    /** (3) driver-service responde 404: 404 DRIVER_NOT_FOUND y la orden no se toca. */
    @Test
    void missingDriverIsNotFound() {
        givenCreatedOrder();
        when(driverClient.findById(DRIVER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.assign(ORDER_ID, REQUEST))
                .isInstanceOf(ResourceNotFoundException.class)
                .extracting("code").isEqualTo("DRIVER_NOT_FOUND");
        verify(orderRepository, never()).saveAndFlush(any());
    }

    /** (4) Conductor inactivo: 409 DRIVER_NOT_AVAILABLE y la orden no se toca. */
    @Test
    void inactiveDriverIsNotAvailable() {
        givenCreatedOrder();
        when(driverClient.findById(DRIVER_ID)).thenReturn(Optional.of(new DriverInfo(DRIVER_ID, "Ana", false)));

        assertThatThrownBy(() -> service.assign(ORDER_ID, REQUEST))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("DRIVER_NOT_AVAILABLE");
        verify(orderRepository, never()).saveAndFlush(any());
    }

    /** driver-service caído: el 503 se propaga y la orden no se toca. */
    @Test
    void driverServiceDownPropagatesUnavailable() {
        givenCreatedOrder();
        when(driverClient.findById(DRIVER_ID))
                .thenThrow(new DriverServiceUnavailableException("caído", new RuntimeException()));

        assertThatThrownBy(() -> service.assign(ORDER_ID, REQUEST))
                .isInstanceOf(DriverServiceUnavailableException.class);
        verify(orderRepository, never()).saveAndFlush(any());
    }

    /** (5) Todo correcto: se guardan el id y el nombre del conductor y la orden sigue en CREATED. */
    @Test
    void activeDriverIsAssignedAndStatusStaysCreated() {
        givenCreatedOrder();
        when(driverClient.findById(DRIVER_ID)).thenReturn(Optional.of(new DriverInfo(DRIVER_ID, "Ana Pérez", true)));
        when(orderRepository.saveAndFlush(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));

        OrderResponse response = service.assign(ORDER_ID, REQUEST);

        assertThat(response.driverId()).isEqualTo(DRIVER_ID);
        assertThat(response.driverName()).isEqualTo("Ana Pérez");
        assertThat(response.status()).isEqualTo(OrderStatus.CREATED);
    }

    private void givenCreatedOrder() {
        when(orderRepository.findById(ORDER_ID))
                .thenReturn(Optional.of(TestOrders.persisted(ORDER_ID, OrderStatus.CREATED)));
    }
}
