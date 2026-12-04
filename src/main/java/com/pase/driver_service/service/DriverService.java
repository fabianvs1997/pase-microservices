package com.pase.driver_service.service;

import com.pase.driver_service.dto.DriverCreateRequest;
import com.pase.driver_service.dto.DriverResponse;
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


    DriverResponse getDriverById(UUID id);


}
