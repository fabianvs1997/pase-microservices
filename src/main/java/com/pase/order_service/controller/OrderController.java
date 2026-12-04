package com.pase.order_service.controller;

import com.pase.order_service.dto.AssignDriverRequest;
import com.pase.order_service.dto.OrderCreateRequest;
import com.pase.order_service.dto.OrderFilter;
import com.pase.order_service.dto.OrderResponse;
import com.pase.order_service.dto.OrderStatusUpdateRequest;
import com.pase.order_service.dto.PageResponse;
import com.pase.order_service.service.OrderAssignmentService;
import com.pase.order_service.service.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.UUID;

/**
 * API REST de órdenes de transporte, publicada en {@code /api/v1/orders}.
 *
 * <p>Solo traduce HTTP a llamadas a {@link OrderService} y {@link OrderAssignmentService}: la validación de
 * entrada la hace {@code @Valid} y los errores los convierte en {@code application/problem+json} el
 * {@link com.pase.order_service.exception.GlobalExceptionHandler}.
 */
@RestController
@RequestMapping("/api/v1/orders")
@Tag(name = "Órdenes", description = "Creación, consulta, cambio de estado y asignación de conductor")
@ApiResponse(responseCode = "401", description = "Token ausente, inválido o caducado", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
public class OrderController {

    private final OrderService orderService;
    private final OrderAssignmentService assignmentService;

    /**
     * @param orderService      creación, consulta y cambio de estado
     * @param assignmentService asignación de conductor
     */
    public OrderController(OrderService orderService, OrderAssignmentService assignmentService) {
        this.orderService = orderService;
        this.assignmentService = assignmentService;
    }

    /**
     * Crea una orden en {@code CREATED} y sin conductor.
     *
     * @param request origen y destino, validados con {@code @Valid}
     * @return 201 con la orden creada y la cabecera {@code Location} apuntando a ella
     */
    @Operation(summary = "Crear una orden", description = "La orden nace en CREATED y sin conductor.")
    @ApiResponse(responseCode = "201", description = "Orden creada")
    @ApiResponse(responseCode = "400", description = "Error de validación", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping
    public ResponseEntity<OrderResponse> create(@Valid @RequestBody OrderCreateRequest request) {
        OrderResponse created = orderService.create(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    /**
     * @param id id de la orden
     * @return la orden
     */
    @Operation(summary = "Consultar una orden")
    @ApiResponse(responseCode = "200", description = "Orden encontrada")
    @ApiResponse(responseCode = "400", description = "El id no es un UUID válido", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "ORDER_NOT_FOUND", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping("/{id}")
    public OrderResponse getById(@PathVariable UUID id) {
        return orderService.getById(id);
    }

    /**
     * Lista las órdenes que cumplen todos los filtros indicados.
     *
     * @param filter   status, origin y destination (contiene, sin distinguir mayúsculas), from y to (ISO-8601,
     *                 rango de {@code createdAt} con los extremos incluidos)
     * @param pageable paginación; por defecto 20 por página (máximo 100), las más recientes primero
     * @return página de órdenes
     */
    @Operation(summary = "Listar órdenes",
            description = "Filtros opcionales: status, origin y destination (contiene), from y to (rango de createdAt en ISO-8601, p. ej. 2026-12-01T00:00:00Z).")
    @ApiResponse(responseCode = "200", description = "Página de órdenes")
    @ApiResponse(responseCode = "400", description = "Filtro u ordenación no válidos", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping
    public PageResponse<OrderResponse> search(
            @ParameterObject OrderFilter filter,
            @ParameterObject @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return orderService.search(filter, pageable);
    }

    /**
     * Cambia el estado según la máquina de estados: CREATED → IN_TRANSIT → DELIVERED, y CREATED/IN_TRANSIT →
     * CANCELLED.
     *
     * @param id      id de la orden
     * @param request estado de destino
     * @return la orden actualizada
     */
    @Operation(summary = "Cambiar el estado de una orden",
            description = "CREATED → IN_TRANSIT → DELIVERED; CREATED o IN_TRANSIT → CANCELLED. DELIVERED y CANCELLED son terminales.")
    @ApiResponse(responseCode = "200", description = "Estado cambiado")
    @ApiResponse(responseCode = "400", description = "Error de validación", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "ORDER_NOT_FOUND", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "INVALID_STATUS_TRANSITION o CONCURRENT_MODIFICATION", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @PatchMapping("/{id}/status")
    public OrderResponse changeStatus(@PathVariable UUID id, @Valid @RequestBody OrderStatusUpdateRequest request) {
        return orderService.changeStatus(id, request);
    }

    /**
     * Asigna un conductor de driver-service. La orden sigue en {@code CREATED}.
     *
     * @param id      id de la orden
     * @param request conductor a asignar
     * @return la orden con el conductor asignado
     */
    @Operation(summary = "Asignar un conductor a una orden",
            description = "Solo para órdenes en CREATED y conductores activos. Guarda el id y el nombre del conductor; el estado no cambia.")
    @ApiResponse(responseCode = "200", description = "Conductor asignado")
    @ApiResponse(responseCode = "400", description = "Error de validación", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "ORDER_NOT_FOUND o DRIVER_NOT_FOUND", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "ORDER_NOT_ASSIGNABLE, DRIVER_NOT_AVAILABLE o CONCURRENT_MODIFICATION", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "503", description = "DRIVER_SERVICE_UNAVAILABLE: driver-service no responde", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping("/{id}/assign")
    public OrderResponse assign(@PathVariable UUID id, @Valid @RequestBody AssignDriverRequest request) {
        return assignmentService.assign(id, request);
    }
}
