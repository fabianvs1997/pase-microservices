package com.pase.driver_service.repository;

import com.pase.driver_service.entity.Driver;
import com.pase.driver_service.support.PostgresContainerConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import jakarta.persistence.EntityManager;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests de {@link DriverRepository} contra un PostgreSQL real con las migraciones de Flyway aplicadas.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(PostgresContainerConfig.class)
@ActiveProfiles("test")
class DriverRepositoryTest {

    @Autowired
    private DriverRepository driverRepository;

    @Autowired
    private EntityManager entityManager;

    /** Vacía la tabla antes de cada test para que no dependan entre sí. */
    @BeforeEach
    void cleanUp() {
        driverRepository.deleteAll();
    }

    /** Al guardar se genera un UUID y los datos se leen igual que se guardaron. */
    @Test
    void savesDriverAndGeneratesUuid() {
        Driver saved = driverRepository.saveAndFlush(new Driver("Ana Pérez", "LIC-1001", true));

        assertThat(saved.getId()).isNotNull();
        assertThat(driverRepository.findById(saved.getId()))
                .get()
                .extracting(Driver::getName, Driver::getLicenseNumber, Driver::isActive)
                .containsExactly("Ana Pérez", "LIC-1001", true);
    }

    /** {@code findByActiveTrue} devuelve solo los conductores activos. */
    @Test
    void findByActiveTrueReturnsOnlyActiveDrivers() {
        driverRepository.save(new Driver("Active One", "LIC-2001", true));
        driverRepository.save(new Driver("Inactive", "LIC-2002", false));
        driverRepository.save(new Driver("Active Two", "LIC-2003", true));

        Page<Driver> active = driverRepository.findByActiveTrue(PageRequest.of(0, 10));

        assertThat(active.getContent())
                .extracting(Driver::getLicenseNumber)
                .containsExactlyInAnyOrder("LIC-2001", "LIC-2003");
    }

    /** La restricción única de la base de datos impide repetir un número de licencia. */
    @Test
    void licenseNumberMustBeUnique() {
        driverRepository.saveAndFlush(new Driver("First", "LIC-3001", true));

        assertThatThrownBy(() -> driverRepository.saveAndFlush(new Driver("Second", "LIC-3001", true)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /** {@code existsByLicenseNumberIgnoreCase} no distingue mayúsculas de minúsculas. */
    @Test
    void existsByLicenseNumberIgnoresCase() {
        driverRepository.saveAndFlush(new Driver("Case", "LIC-4001", true));

        assertThat(driverRepository.existsByLicenseNumberIgnoreCase("lic-4001")).isTrue();
        assertThat(driverRepository.existsByLicenseNumberIgnoreCase("LIC-9999")).isFalse();
    }

    /** Una actualización hecha sobre una copia con versión antigua falla en lugar de pisar la última. */
    @Test
    void staleUpdateIsRejectedByOptimisticLock() {
        Driver saved = driverRepository.saveAndFlush(new Driver("Versioned", "LIC-5001", true));
        entityManager.detach(saved);

        Driver current = driverRepository.findById(saved.getId()).orElseThrow();
        current.setActive(false);
        driverRepository.saveAndFlush(current);
        assertThat(current.getVersion()).isEqualTo(1);

        saved.setName("Stale");
        assertThatThrownBy(() -> driverRepository.saveAndFlush(saved))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    }
}
