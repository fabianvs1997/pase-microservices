package com.pase.driver_service.repository;

import com.pase.driver_service.entity.Driver;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.UUID;

/**
 * Acceso a datos de la entidad {@link Driver} mediante Spring Data JPA.
 */
@Repository
public interface DriverRepository extends JpaRepository<Driver, UUID> {

    /**
     * Busca los conductores activos.
     *
     * @param pageable paginación y ordenación
     * @return página con los conductores activos
     */
    Page<Driver> findByActiveTrue(Pageable pageable);

    /**
     * Indica si ya existe un conductor con ese número de licencia, sin distinguir mayúsculas de minúsculas.
     *
     * @param licenseNumber número de licencia a comprobar
     * @return {@code true} si ya existe
     */
    boolean existsByLicenseNumberIgnoreCase(String licenseNumber);
}
