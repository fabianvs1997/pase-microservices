package com.pase.driver_service.service;

import com.pase.driver_service.dto.DriverCreateRequest;
import com.pase.driver_service.dto.DriverResponse;
import com.pase.driver_service.dto.DriverUpdateRequest;
import com.pase.driver_service.dto.PageResponse;
import com.pase.driver_service.entity.Driver;
import com.pase.driver_service.exception.DuplicateResourceException;
import com.pase.driver_service.exception.ResourceNotFoundException;
import com.pase.driver_service.mapper.DriverMapper;
import com.pase.driver_service.repository.DriverRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.UUID;

/**
 * Implementación de {@link DriverService} sobre JPA.
 *
 * <p>La unicidad del número de licencia se comprueba antes de guardar para dar un error claro, pero la
 * garantía real es la restricción única de la base de datos (ver {@link #createDriver(DriverCreateRequest)}).
 */
@Service
public class DriverServiceImpl implements DriverService {

    private static final Logger log = LoggerFactory.getLogger(DriverServiceImpl.class);

    private final DriverRepository driverRepository;
    private final DriverMapper driverMapper;

    /**
     * @param driverRepository acceso a datos de los conductores
     * @param driverMapper     conversión entre entidad y DTOs
     */
    public DriverServiceImpl(DriverRepository driverRepository, DriverMapper driverMapper) {
        this.driverRepository = driverRepository;
        this.driverMapper = driverMapper;
    }

    @Override
    @Transactional
    public DriverResponse createDriver(DriverCreateRequest request) {
        Driver driver = driverMapper.toEntity(request);
        // Se normaliza antes de comprobar duplicados para que "lic-1 " y "LIC-1" cuenten como el mismo.
        driver.setName(driver.getName().trim());
        driver.setLicenseNumber(driver.getLicenseNumber().trim().toUpperCase(Locale.ROOT));

        if (driverRepository.existsByLicenseNumberIgnoreCase(driver.getLicenseNumber())) {
            throw new DuplicateResourceException("Driver", "licenseNumber", driver.getLicenseNumber());
        }
        try {
            Driver saved = driverRepository.saveAndFlush(driver);
            log.info("Conductor creado driverId={} active={}", saved.getId(), saved.isActive());
            return driverMapper.toResponse(saved);
        } catch (DataIntegrityViolationException e) {
            // Dos peticiones simultáneas pasaron la comprobación de existencia; la restricción única es la garantía real.
            throw new DuplicateResourceException("Driver", "licenseNumber", driver.getLicenseNumber());
        }
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<DriverResponse> listActiveDrivers(Pageable pageable) {
        return PageResponse.of(driverRepository.findByActiveTrue(pageable).map(driverMapper::toResponse));
    }

    @Override
    @Transactional(readOnly = true)
    public DriverResponse getDriverById(UUID id) {
        return driverRepository.findById(id)
                .map(driverMapper::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Driver", id));
    }

    @Override
    @Transactional
    public DriverResponse updateDriver(UUID id, DriverUpdateRequest request) {
        Driver driver = driverRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Driver", id));
        if (request.name() != null) {
            driver.setName(request.name().trim());
        }
        if (request.active() != null) {
            driver.setActive(request.active());
        }
        // saveAndFlush para que un conflicto de versión (@Version) salte aquí y se responda 409.
        Driver saved = driverRepository.saveAndFlush(driver);
        log.info("Conductor actualizado driverId={} active={}", saved.getId(), saved.isActive());
        return driverMapper.toResponse(saved);
    }
}
