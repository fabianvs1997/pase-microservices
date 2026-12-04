package com.pase.driver_service.controller;

import com.pase.driver_service.dto.DriverCreateRequest;
import com.pase.driver_service.dto.DriverResponse;
import com.pase.driver_service.dto.DriverUpdateRequest;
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
     * Devuelve un conductor, activo o no. Existe para order-service: al asignar un pedido consulta aquí
     * al conductor y es él quien rechaza a los inactivos con 409.
     *
     * @param id identificador del conductor
     * @return el conductor
     */
    @Operation(summary = "Obtener un conductor por id", description = "Devuelve el conductor esté activo o no.")
    @ApiResponse(responseCode = "200", description = "Conductor encontrado")
    @ApiResponse(responseCode = "400", description = "El id no es un UUID válido", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "El conductor no existe", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping("/{id}")
    public DriverResponse getById(@PathVariable UUID id) {
        return driverService.getDriverById(id);
    }

    /**
     * Modifica el nombre y/o el estado de un conductor. Con {@code "active": false} se desactiva y deja de
     * aparecer en el listado de disponibles.
     *
     * @param id      identificador del conductor
     * @param request campos a cambiar, validados con {@code @Valid}
     * @return el conductor actualizado
     */
    @Operation(summary = "Modificar un conductor", description = "Solo se cambian los campos enviados (name, active). El número de licencia no se puede modificar.")
    @ApiResponse(responseCode = "200", description = "Conductor actualizado")
    @ApiResponse(responseCode = "400", description = "Error de validación", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "El conductor no existe", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "Otra petición modificó el conductor a la vez", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @PatchMapping("/{id}")
    public DriverResponse update(@PathVariable UUID id, @Valid @RequestBody DriverUpdateRequest request) {
        return driverService.updateDriver(id, request);
    }
}
