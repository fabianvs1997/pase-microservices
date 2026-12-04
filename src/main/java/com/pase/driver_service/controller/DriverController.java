package com.pase.driver_service.controller;

import com.pase.driver_service.dto.DriverCreateRequest;
import com.pase.driver_service.dto.DriverResponse;
import com.pase.driver_service.dto.PageResponse;
import com.pase.driver_service.service.DriverService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.UUID;

/**
 * API REST de conductores, publicada en {@code /api/v1/drivers}.
 *
 * <p>Solo traduce HTTP a llamadas a {@link DriverService}: la validación de entrada la hace
 * {@code @Valid} y los errores los convierte en {@code application/problem+json} el
 * {@link com.pase.driver_service.exception.GlobalExceptionHandler}.
 */
@RestController
@RequestMapping("/api/v1/drivers")
@Tag(name = "Conductores", description = "Registro de conductores y listado de los disponibles para asignación")
@ApiResponse(responseCode = "401", description = "Token ausente, inválido o caducado", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
public class DriverController {

    private final DriverService driverService;

    /** @param driverService casos de uso de los conductores */
    public DriverController(DriverService driverService) {
        this.driverService = driverService;
    }

    /**
     * Registra un conductor.
     *
     * @param request datos del conductor, validados con {@code @Valid}
     * @return 201 con el conductor creado y la cabecera {@code Location} apuntando a él
     */
    @Operation(summary = "Registrar un conductor", description = "El número de licencia se guarda en mayúsculas y debe ser único. Si no se indica active, se toma true.")
    @ApiResponse(responseCode = "201", description = "Conductor creado")
    @ApiResponse(responseCode = "400", description = "Error de validación", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "El número de licencia ya está registrado", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping
    public ResponseEntity<DriverResponse> create(@Valid @RequestBody DriverCreateRequest request) {
        DriverResponse created = driverService.createDriver(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    /**
     * Lista solo los conductores activos, porque los inactivos no pueden recibir pedidos.
     *
     * @param pageable paginación y ordenación; por defecto 20 por página, ordenados por nombre
     * @return página con los conductores activos
     */
    @Operation(summary = "Listar conductores activos")
    @ApiResponse(responseCode = "200", description = "Página de conductores activos")
    @GetMapping
    public PageResponse<DriverResponse> listActive(@ParameterObject @PageableDefault(size = 20, sort = "name") Pageable pageable) {
        return driverService.listActiveDrivers(pageable);
    }


    /**
     * Returns one driver, active or not. Exists for order-service: when assigning an
     * order it fetches the driver here and rejects inactive ones itself with 409.
     */
    @Operation(summary = "Get a driver by id")
    @ApiResponse(responseCode = "200", description = "Driver found")
    @ApiResponse(responseCode = "404", description = "Driver not found", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping("/{id}")
    public DriverResponse getById(@PathVariable UUID id) {
        return driverService.getDriverById(id);
    }


}
