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
import com.pase.order_service.repository.OrderSpecifications;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Crear, consultar y cambiar el estado de las órdenes. La asignación de conductor está en
 * {@link OrderAssignmentService} porque depende de driver-service.
 */
@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    private final OrderRepository orderRepository;
    private final OrderMapper orderMapper;

    /**
     * @param orderRepository acceso a datos de las órdenes
     * @param orderMapper     conversión entre entidad y DTOs
     */
    public OrderService(OrderRepository orderRepository, OrderMapper orderMapper) {
        this.orderRepository = orderRepository;
        this.orderMapper = orderMapper;
    }

    /**
     * Crea una orden en {@code CREATED} y sin conductor.
     *
     * @param request origen y destino
     * @return la orden creada, con su {@code id} y sus fechas
     */
    @Transactional
    public OrderResponse create(OrderCreateRequest request) {
        Order saved = orderRepository.save(orderMapper.toEntity(request));
        log.info("Orden creada orderId={}", saved.getId());
        return orderMapper.toResponse(saved);
    }

    /**
     * @param id id de la orden
     * @return la orden
     * @throws ResourceNotFoundException {@code ORDER_NOT_FOUND} si no existe
     */
    @Transactional(readOnly = true)
    public OrderResponse getById(UUID id) {
        return orderMapper.toResponse(findOrThrow(id));
    }

    /**
     * @param filter   filtros opcionales
     * @param pageable paginación y orden
     * @return la página de órdenes que cumplen todos los filtros
     */
    @Transactional(readOnly = true)
    public PageResponse<OrderResponse> search(OrderFilter filter, Pageable pageable) {
        return PageResponse.of(orderRepository.findAll(OrderSpecifications.matching(filter), pageable)
                .map(orderMapper::toResponse));
    }

    /**
     * Cambia el estado si la máquina de estados lo permite ({@link OrderStatus#canTransitionTo}).
     *
     * @param id      id de la orden
     * @param request estado de destino
     * @return la orden actualizada
     * @throws ResourceNotFoundException {@code ORDER_NOT_FOUND} si no existe
     * @throws ConflictException         {@code INVALID_STATUS_TRANSITION} si la transición no está permitida
     */
    @Transactional
    public OrderResponse changeStatus(UUID id, OrderStatusUpdateRequest request) {
        Order order = findOrThrow(id);
        OrderStatus current = order.getStatus();
        OrderStatus target = request.status();
        if (!current.canTransitionTo(target)) {
            throw new ConflictException(ConflictException.INVALID_STATUS_TRANSITION,
                    "No se puede pasar una orden de " + current + " a " + target);
        }
        order.setStatus(target);
        // saveAndFlush para que un conflicto de versión (@Version) salte aquí y no al terminar la transacción.
        Order saved = orderRepository.saveAndFlush(order);
        log.info("Estado de orden cambiado orderId={} from={} to={}", id, current, target);
        return orderMapper.toResponse(saved);
    }

    private Order findOrThrow(UUID id) {
        return orderRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Order", id));
    }
}
