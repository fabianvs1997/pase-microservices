package com.pase.driver_service.service;

import com.pase.driver_service.dto.DriverCreateRequest;
import com.pase.driver_service.dto.DriverResponse;
import com.pase.driver_service.dto.DriverUpdateRequest;
import com.pase.driver_service.dto.PageResponse;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

/**
 * Casos de uso de los conductores.
 */
public interface DriverService {

    /**
     * Registra un conductor nuevo. El nombre se recorta y el número de licencia se normaliza
     * (sin espacios y en mayúsculas) antes de guardarlo.
     *
     * @param request datos del conductor
     * @return el conductor creado, con su {@code id} generado
     * @throws com.pase.driver_service.exception.DuplicateResourceException si ya existe un conductor
     *         con ese número de licencia
     */
    DriverResponse createDriver(DriverCreateRequest request);

    /**
     * Lista los conductores activos de forma paginada.
     *
     * @param pageable paginación y ordenación
     * @return página con los conductores activos
     */
    PageResponse<DriverResponse> listActiveDrivers(Pageable pageable);

    /**
     * Busca un conductor por su {@code id}, esté activo o no. Lo usa order-service al asignar un pedido:
     * él mismo rechaza a los conductores inactivos.
     *
     * @param id identificador del conductor
     * @return el conductor
     * @throws com.pase.driver_service.exception.ResourceNotFoundException si no existe
     */
    DriverResponse getDriverById(UUID id);

    /**
     * Modifica el nombre y/o el estado de un conductor. Solo se cambian los campos no nulos; el nombre se recorta.
     *
     * @param id      identificador del conductor
     * @param request cambios a aplicar
     * @return el conductor actualizado
     * @throws com.pase.driver_service.exception.ResourceNotFoundException si no existe
     */
    DriverResponse updateDriver(UUID id, DriverUpdateRequest request);
}
