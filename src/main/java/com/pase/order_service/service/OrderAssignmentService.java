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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * Asigna un conductor de driver-service a una orden.
 *
 * <p>No hay transacción alrededor de todo el método a propósito: la llamada a driver-service puede tardar
 * varios segundos y no debe tener una conexión de base de datos ocupada mientras tanto. Si la orden cambia
 * entre la lectura y el guardado (por ejemplo, la cancelan), el {@code @Version} de {@link Order} hace fallar
 * el guardado en lugar de sobrescribir el cambio.
 */
@Service
public class OrderAssignmentService {

    private static final Logger log = LoggerFactory.getLogger(OrderAssignmentService.class);

    private final OrderRepository orderRepository;
    private final DriverClient driverClient;
    private final OrderMapper orderMapper;

    /**
     * @param orderRepository acceso a datos de las órdenes
     * @param driverClient    consulta de conductores en driver-service
     * @param orderMapper     conversión entre entidad y DTOs
     */
    public OrderAssignmentService(OrderRepository orderRepository, DriverClient driverClient,
                                  OrderMapper orderMapper) {
        this.orderRepository = orderRepository;
        this.driverClient = driverClient;
        this.orderMapper = orderMapper;
    }

    /**
     * Comprueba, en este orden: que la orden existe, que está en {@code CREATED}, que el conductor existe y
     * que está activo. Después guarda su id y su nombre en la orden. El estado no cambia.
     *
     * @param orderId id de la orden
     * @param request conductor a asignar
     * @return la orden con el conductor asignado
     * @throws ResourceNotFoundException         {@code ORDER_NOT_FOUND} o {@code DRIVER_NOT_FOUND}
     * @throws ConflictException                 {@code ORDER_NOT_ASSIGNABLE} o {@code DRIVER_NOT_AVAILABLE}
     * @throws DriverServiceUnavailableException si driver-service no responde
     */
    public OrderResponse assign(UUID orderId, AssignDriverRequest request) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order", orderId));
        if (order.getStatus() != OrderStatus.CREATED) {
            throw new ConflictException(ConflictException.ORDER_NOT_ASSIGNABLE,
                    "Solo se puede asignar conductor a órdenes en CREATED; esta está en " + order.getStatus());
        }

        UUID driverId = request.driverId();
        DriverInfo driver = driverClient.findById(driverId)
                .orElseThrow(() -> new ResourceNotFoundException("Driver", driverId));
        if (!driver.active()) {
            throw new ConflictException(ConflictException.DRIVER_NOT_AVAILABLE,
                    "El conductor " + driverId + " está inactivo");
        }

        order.setDriverId(driver.id());
        order.setDriverName(driver.name());
        Order saved = orderRepository.saveAndFlush(order);
        log.info("Conductor asignado orderId={} driverId={}", orderId, driverId);
        return orderMapper.toResponse(saved);
    }
}
