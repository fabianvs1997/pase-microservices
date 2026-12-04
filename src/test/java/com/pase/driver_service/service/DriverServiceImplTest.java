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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests unitarios de {@link DriverServiceImpl} con el repositorio simulado (Mockito) y el mapper real.
 */
@ExtendWith(MockitoExtension.class)
class DriverServiceImplTest {

    @Mock
    private DriverRepository driverRepository;

    private final DriverMapper driverMapper = Mappers.getMapper(DriverMapper.class);

    private DriverServiceImpl service;

    /** Crea el servicio con el repositorio simulado antes de cada test. */
    @BeforeEach
    void setUp() {
        service = new DriverServiceImpl(driverRepository, driverMapper);
    }

    /** Si no se indica {@code active}, el conductor se guarda activo y se devuelve con su {@code id}. */
    @Test
    void createDriverSavesActiveDriverByDefault() {
        when(driverRepository.existsByLicenseNumberIgnoreCase("LIC-10001")).thenReturn(false);
        when(driverRepository.saveAndFlush(any(Driver.class))).thenAnswer(inv -> withId(inv.getArgument(0)));

        DriverResponse response = service.createDriver(new DriverCreateRequest("Ana", "LIC-10001", null));

        ArgumentCaptor<Driver> saved = ArgumentCaptor.forClass(Driver.class);
        verify(driverRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().isActive()).isTrue();
        assertThat(response.id()).isNotNull();
        assertThat(response.name()).isEqualTo("Ana");
        assertThat(response.active()).isTrue();
    }

    /** El nombre se recorta y el número de licencia se pasa a mayúsculas antes de guardar. */
    @Test
    void createDriverTrimsAndUppercasesLicenseNumber() {
        when(driverRepository.existsByLicenseNumberIgnoreCase("LIC-10002")).thenReturn(false);
        when(driverRepository.saveAndFlush(any(Driver.class))).thenAnswer(inv -> withId(inv.getArgument(0)));

        DriverResponse response = service.createDriver(new DriverCreateRequest("  Ana  ", "lic-10002", true));

        assertThat(response.licenseNumber()).isEqualTo("LIC-10002");
        assertThat(response.name()).isEqualTo("Ana");
    }

    /** Si la licencia ya existe se lanza {@link DuplicateResourceException} y no se guarda nada. */
    @Test
    void createDriverRejectsDuplicateLicenseNumber() {
        when(driverRepository.existsByLicenseNumberIgnoreCase("LIC-10003")).thenReturn(true);

        assertThatThrownBy(() -> service.createDriver(new DriverCreateRequest("Ana", "LIC-10003", true)))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("LIC-10003");
        verify(driverRepository, never()).saveAndFlush(any());
    }

    /** Si la restricción única falla por una carrera entre peticiones, se traduce a {@link DuplicateResourceException}. */
    @Test
    void createDriverTranslatesUniqueConstraintRaceIntoDuplicate() {
        when(driverRepository.existsByLicenseNumberIgnoreCase("LIC-10004")).thenReturn(false);
        when(driverRepository.saveAndFlush(any(Driver.class)))
                .thenThrow(new DataIntegrityViolationException("uk_drivers_license_number"));

        assertThatThrownBy(() -> service.createDriver(new DriverCreateRequest("Ana", "LIC-10004", true)))
                .isInstanceOf(DuplicateResourceException.class);
    }

    /** El listado devuelve lo que el repositorio informa como activo, con los metadatos de paginación. */
    @Test
    void listActiveDriversReturnsOnlyWhatRepositoryReportsAsActive() {
        Pageable pageable = PageRequest.of(0, 20);
        Driver active = withId(new Driver("Luis", "LIC-20001", true));
        when(driverRepository.findByActiveTrue(pageable)).thenReturn(new PageImpl<>(List.of(active), pageable, 1));

        PageResponse<DriverResponse> page = service.listActiveDrivers(pageable);

        assertThat(page.content()).extracting(DriverResponse::licenseNumber).containsExactly("LIC-20001");
        assertThat(page.totalElements()).isEqualTo(1);
        assertThat(page.page()).isZero();
        assertThat(page.size()).isEqualTo(20);
    }

    /** Un conductor existente se devuelve aunque esté inactivo. */
    @Test
    void getDriverByIdReturnsInactiveDriverToo() {
        Driver inactive = withId(new Driver("Luis", "LIC-30001", false));
        when(driverRepository.findById(inactive.getId())).thenReturn(Optional.of(inactive));

        DriverResponse response = service.getDriverById(inactive.getId());

        assertThat(response.id()).isEqualTo(inactive.getId());
        assertThat(response.active()).isFalse();
    }

    /** Un id inexistente lanza {@link ResourceNotFoundException}. */
    @Test
    void getDriverByIdThrowsWhenMissing() {
        UUID id = UUID.randomUUID();
        when(driverRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getDriverById(id))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining(id.toString());
    }

    /** Solo se cambia lo enviado: aquí el estado, y el nombre se mantiene. */
    @Test
    void updateDriverChangesOnlyProvidedFields() {
        Driver driver = withId(new Driver("Luis", "LIC-30002", true));
        when(driverRepository.findById(driver.getId())).thenReturn(Optional.of(driver));
        when(driverRepository.saveAndFlush(driver)).thenReturn(driver);

        DriverResponse response = service.updateDriver(driver.getId(), new DriverUpdateRequest(null, false));

        assertThat(response.active()).isFalse();
        assertThat(response.name()).isEqualTo("Luis");
    }

    /** El nombre nuevo se guarda recortado. */
    @Test
    void updateDriverTrimsName() {
        Driver driver = withId(new Driver("Luis", "LIC-30003", true));
        when(driverRepository.findById(driver.getId())).thenReturn(Optional.of(driver));
        when(driverRepository.saveAndFlush(driver)).thenReturn(driver);

        DriverResponse response = service.updateDriver(driver.getId(), new DriverUpdateRequest("  Luis Pérez ", null));

        assertThat(response.name()).isEqualTo("Luis Pérez");
        assertThat(response.active()).isTrue();
    }

    /** Modificar un conductor inexistente lanza {@link ResourceNotFoundException} y no guarda nada. */
    @Test
    void updateDriverThrowsWhenMissing() {
        UUID id = UUID.randomUUID();
        when(driverRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.updateDriver(id, new DriverUpdateRequest(null, false)))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(driverRepository, never()).saveAndFlush(any());
    }

    /** Simula el {@code id} que asignaría la base de datos al guardar. */
    private static Driver withId(Driver driver) {
        driver.setId(UUID.randomUUID());
        return driver;
    }
}
