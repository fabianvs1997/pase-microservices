package com.pase.driver_service.mapper;

import com.pase.driver_service.dto.DriverCreateRequest;
import com.pase.driver_service.dto.DriverResponse;
import com.pase.driver_service.entity.Driver;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests unitarios de {@link DriverMapper}, sin contexto de Spring.
 */
class DriverMapperTest {

    private final DriverMapper mapper = Mappers.getMapper(DriverMapper.class);

    /** Si {@code active} viene a {@code null}, el conductor queda activo. */
    @Test
    void activeDefaultsToTrueWhenOmitted() {
        Driver driver = mapper.toEntity(new DriverCreateRequest("Ana", "LIC-12345", null));

        assertThat(driver.isActive()).isTrue();
        assertThat(driver.getName()).isEqualTo("Ana");
        assertThat(driver.getLicenseNumber()).isEqualTo("LIC-12345");
        assertThat(driver.getId()).isNull();
    }

    /** Un {@code active=false} explícito se respeta. */
    @Test
    void respectsExplicitInactiveFlag() {
        assertThat(mapper.toEntity(new DriverCreateRequest("Ana", "LIC-12345", false)).isActive()).isFalse();
    }

    /** La entidad se convierte en el DTO de respuesta con todos sus campos. */
    @Test
    void mapsDriverToResponse() {
        Driver driver = new Driver("Ana", "LIC-12345", true);
        driver.setId(UUID.randomUUID());

        assertThat(mapper.toResponse(driver))
                .isEqualTo(new DriverResponse(driver.getId(), "Ana", "LIC-12345", true));
    }

    /** Una entrada {@code null} produce {@code null}. */
    @Test
    void nullInputsMapToNull() {
        assertThat(mapper.toEntity(null)).isNull();
        assertThat(mapper.toResponse(null)).isNull();
    }
}
