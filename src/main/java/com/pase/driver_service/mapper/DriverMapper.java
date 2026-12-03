package com.pase.driver_service.mapper;

import com.pase.driver_service.dto.DriverCreateRequest;
import com.pase.driver_service.dto.DriverResponse;
import com.pase.driver_service.entity.Driver;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * Conversión entre la entidad {@link Driver} y sus DTOs. MapStruct genera la implementación
 * en tiempo de compilación como un bean de Spring.
 */
@Mapper(componentModel = "spring")
public interface DriverMapper {

    /**
     * Convierte la petición de alta en una entidad nueva. El {@code id} se ignora (lo genera la base de datos)
     * y {@code active} toma {@code true} si viene a {@code null}.
     *
     * @param request datos del conductor a registrar
     * @return la entidad sin persistir, o {@code null} si {@code request} es {@code null}
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "active", defaultValue = "true")
    Driver toEntity(DriverCreateRequest request);

    /**
     * Convierte una entidad en la respuesta que se envía al cliente.
     *
     * @param driver entidad de origen
     * @return el DTO de respuesta, o {@code null} si {@code driver} es {@code null}
     */
    DriverResponse toResponse(Driver driver);
}
