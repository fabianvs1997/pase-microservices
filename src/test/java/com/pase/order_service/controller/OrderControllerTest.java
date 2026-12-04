package com.pase.order_service.controller;

import com.pase.order_service.dto.AssignDriverRequest;
import com.pase.order_service.dto.OrderCreateRequest;
import com.pase.order_service.dto.OrderFilter;
import com.pase.order_service.dto.OrderResponse;
import com.pase.order_service.dto.OrderStatusUpdateRequest;
import com.pase.order_service.dto.PageResponse;
import com.pase.order_service.entity.OrderStatus;
import com.pase.order_service.exception.ConflictException;
import com.pase.order_service.exception.DriverServiceUnavailableException;
import com.pase.order_service.exception.ResourceNotFoundException;
import com.pase.order_service.service.OrderAssignmentService;
import com.pase.order_service.service.OrderService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Tests de la capa web de {@link OrderController} con MockMvc: los servicios están simulados y los filtros
 * desactivados, así que se prueban el mapeo HTTP, la validación y el formato de los errores.
 */
@WebMvcTest(OrderController.class)
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("test")
class OrderControllerTest {

    private static final String ORDERS = "/api/v1/orders";
    private static final UUID ID = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final UUID DRIVER_ID = UUID.fromString("3f1c2a9e-8b7d-4c6e-9a1b-2d3e4f5a6b7c");
    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private OrderService orderService;

    @MockitoBean
    private OrderAssignmentService assignmentService;

    // ---- POST /api/v1/orders ----

    /** Una orden válida responde 201 con Location y el cuerpo del contrato (CREATED, sin conductor). */
    @Test
    void createReturns201WithLocation() throws Exception {
        when(orderService.create(new OrderCreateRequest("A", "B"))).thenReturn(order(OrderStatus.CREATED, null, null));

        mvc.perform(post(ORDERS).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"origin": "A", "destination": "B"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", endsWith(ORDERS + "/" + ID)))
                .andExpect(jsonPath("$.id").value(ID.toString()))
                .andExpect(jsonPath("$.status").value("CREATED"))
                .andExpect(jsonPath("$.origin").value("A"))
                .andExpect(jsonPath("$.destination").value("B"))
                .andExpect(jsonPath("$.driverId").isEmpty())
                .andExpect(jsonPath("$.driverName").isEmpty())
                .andExpect(jsonPath("$.createdAt").value("2026-12-01T10:00:00Z"))
                .andExpect(jsonPath("$.updatedAt").value("2026-12-01T10:00:00Z"));
    }

    /** Origen en blanco y destino de más de 200 caracteres: 400 con los dos campos, sin llegar al servicio. */
    @Test
    void createWithInvalidFieldsReturns400() throws Exception {
        mvc.perform(post(ORDERS).contentType(MediaType.APPLICATION_JSON)
                        .header("Accept-Language", "en")
                        .content("""
                                {"origin": " ", "destination": "%s"}
                                """.formatted("x".repeat(201))))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"))
                .andExpect(jsonPath("$.detail").value("La validación de la petición falló: 2 campo(s) no válido(s)"))
                .andExpect(jsonPath("$.errors[?(@.field == 'origin')].message").value("no debe estar vacío"))
                .andExpect(jsonPath("$.errors[?(@.field == 'destination')]").exists());
        verifyNoInteractions(orderService);
    }

    /** Sin cuerpo o con JSON roto: 400 con un mensaje claro. */
    @Test
    void createWithBrokenJsonReturns400() throws Exception {
        mvc.perform(post(ORDERS).contentType(MediaType.APPLICATION_JSON).content("{\"origin\": "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("El cuerpo de la petición no es un JSON válido"));
    }

    // ---- GET /api/v1/orders/{id} ----

    /** Una orden existente responde 200. */
    @Test
    void getByIdReturns200() throws Exception {
        when(orderService.getById(ID)).thenReturn(order(OrderStatus.CREATED, null, null));

        mvc.perform(get(ORDERS + "/" + ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(ID.toString()));
    }

    /** Una orden inexistente responde 404 ORDER_NOT_FOUND en problem+json. */
    @Test
    void getByIdOfMissingOrderReturns404() throws Exception {
        when(orderService.getById(ID)).thenThrow(new ResourceNotFoundException("Order", ID));

        mvc.perform(get(ORDERS + "/" + ID))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("ORDER_NOT_FOUND"))
                .andExpect(jsonPath("$.type").value("urn:problem-type:transport-orders:order-not-found"))
                .andExpect(jsonPath("$.instance").value(ORDERS + "/" + ID));
    }

    /** Un id que no es UUID responde 400 INVALID_PARAMETER. */
    @Test
    void getByIdWithMalformedUuidReturns400() throws Exception {
        mvc.perform(get(ORDERS + "/no-es-un-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"));
    }

    // ---- GET /api/v1/orders ----

    /** Sin parámetros: página 0 de 20, las más recientes primero, sin filtros. */
    @Test
    void searchUsesDefaultPagingAndSort() throws Exception {
        when(orderService.search(any(), any())).thenReturn(new PageResponse<>(List.of(), 0, 20, 0, 0));

        mvc.perform(get(ORDERS)).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(orderService).search(eq(new OrderFilter(null, null, null, null, null)), pageable.capture());
        assertThat(pageable.getValue().getPageNumber()).isZero();
        assertThat(pageable.getValue().getPageSize()).isEqualTo(20);
        assertThat(pageable.getValue().getSort()).isEqualTo(Sort.by(Sort.Direction.DESC, "createdAt"));
    }

    /** Los filtros llegan al servicio con sus tipos: estado como enum y fechas ISO como Instant. */
    @Test
    void searchBindsAllFilters() throws Exception {
        when(orderService.search(any(), any())).thenReturn(
                new PageResponse<>(List.of(order(OrderStatus.CREATED, null, null)), 1, 5, 6, 2));

        mvc.perform(get(ORDERS)
                        .param("status", "CREATED")
                        .param("origin", "cdmx")
                        .param("destination", "puebla")
                        .param("from", "2026-12-01T00:00:00Z")
                        .param("to", "2026-12-31T23:59:59Z")
                        .param("page", "1")
                        .param("size", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(ID.toString()))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.totalPages").value(2));

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(orderService).search(eq(new OrderFilter(OrderStatus.CREATED, "cdmx", "puebla",
                Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2026-12-31T23:59:59Z"))), pageable.capture());
        assertThat(pageable.getValue().getPageSize()).isEqualTo(5);
    }

    /** Un estado o una fecha no válidos en los filtros responden 400 y no llegan al servicio. */
    @Test
    void searchWithInvalidFilterReturns400() throws Exception {
        mvc.perform(get(ORDERS).param("status", "LOST"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("status"))
                .andExpect(jsonPath("$.errors[0].message").value(
                        "valor no válido; se esperaba uno de [CREATED, IN_TRANSIT, DELIVERED, CANCELLED]"));
        mvc.perform(get(ORDERS).param("from", "ayer"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("from"))
                .andExpect(jsonPath("$.errors[0].message").value(
                        "valor no válido; se esperaba una fecha ISO-8601, por ejemplo 2026-12-01T00:00:00Z"));
        verifyNoInteractions(orderService);
    }

    // ---- PATCH /api/v1/orders/{id}/status ----

    /** Una transición permitida responde 200 con el nuevo estado. */
    @Test
    void changeStatusReturns200() throws Exception {
        when(orderService.changeStatus(ID, new OrderStatusUpdateRequest(OrderStatus.IN_TRANSIT)))
                .thenReturn(order(OrderStatus.IN_TRANSIT, null, null));

        mvc.perform(patch(ORDERS + "/" + ID + "/status").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"IN_TRANSIT\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_TRANSIT"));
    }

    /** Una transición no permitida responde 409 INVALID_STATUS_TRANSITION. */
    @Test
    void invalidTransitionReturns409() throws Exception {
        when(orderService.changeStatus(eq(ID), any())).thenThrow(new ConflictException(
                ConflictException.INVALID_STATUS_TRANSITION, "No se puede pasar una orden de IN_TRANSIT a CREATED"));

        mvc.perform(patch(ORDERS + "/" + ID + "/status").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"CREATED\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATUS_TRANSITION"))
                .andExpect(jsonPath("$.detail").value("No se puede pasar una orden de IN_TRANSIT a CREATED"));
    }

    /** Un estado desconocido responde 400 indicando los valores permitidos. */
    @Test
    void unknownStatusReturns400() throws Exception {
        mvc.perform(patch(ORDERS + "/" + ID + "/status").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"LOST\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(
                        "El campo 'status' tiene un valor no válido 'LOST'; se esperaba uno de [CREATED, IN_TRANSIT, DELIVERED, CANCELLED]"));
        verifyNoInteractions(orderService);
    }

    /** Sin estado responde 400. */
    @Test
    void missingStatusReturns400() throws Exception {
        mvc.perform(patch(ORDERS + "/" + ID + "/status").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("status"));
    }

    /** Si otra petición modificó la orden a la vez, 409 CONCURRENT_MODIFICATION. */
    @Test
    void concurrentModificationReturns409() throws Exception {
        when(orderService.changeStatus(eq(ID), any()))
                .thenThrow(new ObjectOptimisticLockingFailureException("Order", ID));

        mvc.perform(patch(ORDERS + "/" + ID + "/status").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"CANCELLED\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONCURRENT_MODIFICATION"));
    }

    // ---- POST /api/v1/orders/{id}/assign ----

    /** Una asignación correcta responde 200 con el conductor y el estado sin cambiar. */
    @Test
    void assignReturns200() throws Exception {
        when(assignmentService.assign(ID, new AssignDriverRequest(DRIVER_ID)))
                .thenReturn(order(OrderStatus.CREATED, DRIVER_ID, "Ana Pérez"));

        mvc.perform(post(ORDERS + "/" + ID + "/assign").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"driverId\": \"%s\"}".formatted(DRIVER_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CREATED"))
                .andExpect(jsonPath("$.driverId").value(DRIVER_ID.toString()))
                .andExpect(jsonPath("$.driverName").value("Ana Pérez"));
    }

    /** Sin {@code driverId} responde 400. */
    @Test
    void assignWithoutDriverIdReturns400() throws Exception {
        mvc.perform(post(ORDERS + "/" + ID + "/assign").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("driverId"));
        verifyNoInteractions(assignmentService);
    }

    /** Conductor inexistente: 404 DRIVER_NOT_FOUND. */
    @Test
    void assignMissingDriverReturns404() throws Exception {
        when(assignmentService.assign(eq(ID), any())).thenThrow(new ResourceNotFoundException("Driver", DRIVER_ID));

        assign().andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("DRIVER_NOT_FOUND"));
    }

    /** Orden fuera de CREATED: 409 ORDER_NOT_ASSIGNABLE. */
    @Test
    void assignToNonCreatedOrderReturns409() throws Exception {
        when(assignmentService.assign(eq(ID), any()))
                .thenThrow(new ConflictException(ConflictException.ORDER_NOT_ASSIGNABLE, "no asignable"));

        assign().andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ORDER_NOT_ASSIGNABLE"));
    }

    /** Conductor inactivo: 409 DRIVER_NOT_AVAILABLE. */
    @Test
    void assignInactiveDriverReturns409() throws Exception {
        when(assignmentService.assign(eq(ID), any()))
                .thenThrow(new ConflictException(ConflictException.DRIVER_NOT_AVAILABLE, "inactivo"));

        assign().andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DRIVER_NOT_AVAILABLE"));
    }

    /** driver-service caído: 503 DRIVER_SERVICE_UNAVAILABLE, no 500. */
    @Test
    void assignWithDriverServiceDownReturns503() throws Exception {
        when(assignmentService.assign(eq(ID), any())).thenThrow(
                new DriverServiceUnavailableException("driver-service no está disponible", new RuntimeException()));

        assign().andExpect(status().isServiceUnavailable())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("DRIVER_SERVICE_UNAVAILABLE"));
    }

    /** Un error no previsto responde 500 INTERNAL_ERROR sin detalles internos. */
    @Test
    void unexpectedErrorReturns500WithoutInternals() throws Exception {
        when(assignmentService.assign(eq(ID), any())).thenThrow(new IllegalStateException("detalle interno secreto"));

        assign().andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.detail", not(containsString("secreto"))));
    }

    private org.springframework.test.web.servlet.ResultActions assign() throws Exception {
        return mvc.perform(post(ORDERS + "/" + ID + "/assign").contentType(MediaType.APPLICATION_JSON)
                .content("{\"driverId\": \"%s\"}".formatted(DRIVER_ID)));
    }

    private static OrderResponse order(OrderStatus status, UUID driverId, String driverName) {
        return new OrderResponse(ID, status, "A", "B", driverId, driverName, NOW, NOW);
    }
}
