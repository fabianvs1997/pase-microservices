package com.pase.order_service.mapper;

import com.pase.order_service.dto.OrderCreateRequest;
import com.pase.order_service.dto.OrderResponse;
import com.pase.order_service.entity.Order;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * Conversión entre la entidad {@link Order} y sus DTOs. MapStruct genera la implementación
 * en tiempo de compilación como un bean de Spring.
 */
@Mapper(componentModel = "spring")
public interface OrderMapper {

    /**
     * Convierte la petición de alta en una orden nueva. El estado queda en {@code CREATED} y sin conductor:
     * esos campos no vienen en la petición.
     *
     * @param request datos de la orden a crear
     * @return la entidad sin persistir, o {@code null} si {@code request} es {@code null}
     */
    @Mapping(target = "status", ignore = true)
    @Mapping(target = "driverId", ignore = true)
    @Mapping(target = "driverName", ignore = true)
    Order toEntity(OrderCreateRequest request);

    /**
     * Convierte una entidad en la respuesta que se envía al cliente.
     *
     * @param order entidad de origen
     * @return el DTO de respuesta, o {@code null} si {@code order} es {@code null}
     */
    OrderResponse toResponse(Order order);
}
