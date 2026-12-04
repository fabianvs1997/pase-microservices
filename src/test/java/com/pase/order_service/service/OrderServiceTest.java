package com.pase.order_service.service;

import com.pase.order_service.dto.OrderCreateRequest;
import com.pase.order_service.dto.OrderFilter;
import com.pase.order_service.dto.OrderResponse;
import com.pase.order_service.dto.OrderStatusUpdateRequest;
import com.pase.order_service.dto.PageResponse;
import com.pase.order_service.entity.Order;
import com.pase.order_service.entity.OrderStatus;
import com.pase.order_service.exception.ConflictException;
import com.pase.order_service.exception.ResourceNotFoundException;
import com.pase.order_service.mapper.OrderMapper;
import com.pase.order_service.repository.OrderRepository;
import com.pase.order_service.support.TestOrders;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests unitarios de {@link OrderService} con el repositorio simulado (Mockito) y el mapper real.
 */
@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    private static final UUID ID = UUID.randomUUID();

    @Mock
    private OrderRepository orderRepository;

    private final OrderMapper orderMapper = Mappers.getMapper(OrderMapper.class);

    private OrderService service;

    @BeforeEach
    void setUp() {
        service = new OrderService(orderRepository, orderMapper);
    }

    /** Crear guarda una orden en CREATED, sin conductor, con el origen y el destino pedidos. */
    @Test
    void createSavesOrderInCreatedWithoutDriver() {
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));

        OrderResponse response = service.create(new OrderCreateRequest("A", "B"));

        ArgumentCaptor<Order> saved = ArgumentCaptor.forClass(Order.class);
        verify(orderRepository).save(saved.capture());
        assertThat(saved.getValue().getStatus()).isEqualTo(OrderStatus.CREATED);
        assertThat(response.origin()).isEqualTo("A");
        assertThat(response.destination()).isEqualTo("B");
        assertThat(response.status()).isEqualTo(OrderStatus.CREATED);
        assertThat(response.driverId()).isNull();
        assertThat(response.driverName()).isNull();
    }

    /** Una orden existente se devuelve. */
    @Test
    void getByIdReturnsOrder() {
        when(orderRepository.findById(ID)).thenReturn(Optional.of(TestOrders.persisted(ID, OrderStatus.CREATED)));

        assertThat(service.getById(ID).id()).isEqualTo(ID);
    }

    /** Una orden inexistente es 404 ORDER_NOT_FOUND. */
    @Test
    void getByIdOfMissingOrderIsNotFound() {
        when(orderRepository.findById(ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getById(ID))
                .isInstanceOf(ResourceNotFoundException.class)
                .extracting("code").isEqualTo("ORDER_NOT_FOUND");
    }

    /** La búsqueda pasa la paginación al repositorio y devuelve la página con sus metadatos. */
    @Test
    @SuppressWarnings("unchecked")
    void searchReturnsPageOfResponses() {
        PageRequest pageable = PageRequest.of(0, 20);
        when(orderRepository.findAll(any(Specification.class), eq(pageable)))
                .thenReturn(new PageImpl<>(List.of(TestOrders.persisted(ID, OrderStatus.CREATED)), pageable, 1));

        PageResponse<OrderResponse> page = service.search(
                new OrderFilter(OrderStatus.CREATED, null, null, null, null), pageable);

        assertThat(page.content()).extracting(OrderResponse::id).containsExactly(ID);
        assertThat(page.totalElements()).isEqualTo(1);
        assertThat(page.size()).isEqualTo(20);
    }

    /** Una transición permitida cambia el estado y se guarda. */
    @Test
    void changeStatusAppliesAllowedTransition() {
        when(orderRepository.findById(ID)).thenReturn(Optional.of(TestOrders.persisted(ID, OrderStatus.CREATED)));
        when(orderRepository.saveAndFlush(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));

        OrderResponse response = service.changeStatus(ID, new OrderStatusUpdateRequest(OrderStatus.IN_TRANSIT));

        assertThat(response.status()).isEqualTo(OrderStatus.IN_TRANSIT);
    }

    /** Una transición no permitida es 409 INVALID_STATUS_TRANSITION y no se guarda nada. */
    @Test
    void changeStatusRejectsInvalidTransition() {
        when(orderRepository.findById(ID)).thenReturn(Optional.of(TestOrders.persisted(ID, OrderStatus.IN_TRANSIT)));

        assertThatThrownBy(() -> service.changeStatus(ID, new OrderStatusUpdateRequest(OrderStatus.CREATED)))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("IN_TRANSIT a CREATED")
                .extracting("code").isEqualTo("INVALID_STATUS_TRANSITION");
        verify(orderRepository, never()).saveAndFlush(any());
    }

    /** Cambiar el estado de una orden inexistente es 404. */
    @Test
    void changeStatusOfMissingOrderIsNotFound() {
        when(orderRepository.findById(ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.changeStatus(ID, new OrderStatusUpdateRequest(OrderStatus.CANCELLED)))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
