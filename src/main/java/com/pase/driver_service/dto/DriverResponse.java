package com.pase.driver_service.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.UUID;

/**
 * Representación de un conductor que se devuelve al cliente.
 *
 * @param id            identificador único del conductor
 * @param name          nombre completo
 * @param licenseNumber número de licencia
 * @param active        si el conductor está activo
 */
@Schema(description = "Un conductor")
public record DriverResponse(UUID id, String name, String licenseNumber, boolean active) {
}