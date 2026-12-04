package com.pase.order_service;

import com.jayway.jsonpath.JsonPath;
import com.pase.order_service.support.PostgresContainerConfig;
import com.pase.order_service.support.TestTokens;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * La prueba manual clave, automatizada de punta a punta: aplicación completa, PostgreSQL real y un
 * driver-service simulado por HTTP al que llama el {@code DriverClient} real.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresContainerConfig.class)
@ActiveProfiles("test")
class OrderFlowIntegrationTest {

    private static final String ACTIVE = "aaaaaaaa-0000-0000-0000-000000000001";
    private static final String INACTIVE = "aaaaaaaa-0000-0000-0000-000000000002";
    private static final String MISSING = "aaaaaaaa-0000-0000-0000-000000000003";
    private static final String BROKEN = "aaaaaaaa-0000-0000-0000-000000000004";

    /** Respuestas del driver-service simulado: id → (estado HTTP, cuerpo). */
    private static final Map<String, Map.Entry<Integer, String>> DRIVERS = Map.of(
            ACTIVE, Map.entry(200, "{\"id\":\"%s\",\"name\":\"Ana Pérez\",\"licenseNumber\":\"LIC-1\",\"active\":true}".formatted(ACTIVE)),
            INACTIVE, Map.entry(200, "{\"id\":\"%s\",\"name\":\"Luis\",\"licenseNumber\":\"LIC-2\",\"active\":false}".formatted(INACTIVE)),
            MISSING, Map.entry(404, "{\"code\":\"DRIVER_NOT_FOUND\"}"),
            BROKEN, Map.entry(500, "{}"));
    private static final List<String> RECEIVED_AUTHORIZATIONS = new CopyOnWriteArrayList<>();
    private static final HttpServer DRIVER_SERVICE = startDriverService();

    private final String bearer = "Bearer " + TestTokens.valid("operador@example.com", "USER");

    @Autowired
    private MockMvc mvc;

    @DynamicPropertySource
    static void driverServiceUrl(DynamicPropertyRegistry registry) {
        registry.add("app.driver-service.url", () -> "http://localhost:" + DRIVER_SERVICE.getAddress().getPort());
    }

    @AfterAll
    static void stopDriverService() {
        DRIVER_SERVICE.stop(0);
    }

    /**
     * Crear (201) → asignar inactivo (409) → asignar activo (200, con nombre) → IN_TRANSIT (200) → CREATED (409)
     * → el listado de CREATED ya no la incluye.
     */
    @Test
    void keyManualFlow() throws Exception {
        String id = create()
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("CREATED"))
                .andExpect(jsonPath("$.driverId").isEmpty())
                .andReturn().getResponse().getContentAsString();
        id = JsonPath.read(id, "$.id");

        assign(id, INACTIVE)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DRIVER_NOT_AVAILABLE"));

        assign(id, ACTIVE)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CREATED"))
                .andExpect(jsonPath("$.driverId").value(ACTIVE))
                .andExpect(jsonPath("$.driverName").value("Ana Pérez"));
        assertThat(RECEIVED_AUTHORIZATIONS).as("driver-service recibe el token del usuario").contains(bearer);

        changeStatus(id, "IN_TRANSIT").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("IN_TRANSIT"));
        changeStatus(id, "CREATED")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATUS_TRANSITION"));

        mvc.perform(get("/api/v1/orders").param("status", "CREATED").header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id", not(hasItem(id))));
        mvc.perform(get("/api/v1/orders/" + id).header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.driverName").value("Ana Pérez"));
    }

    /** Conductor inexistente en driver-service: 404 DRIVER_NOT_FOUND. */
    @Test
    void assigningMissingDriverReturns404() throws Exception {
        String id = JsonPath.read(create().andReturn().getResponse().getContentAsString(), "$.id");

        assign(id, MISSING).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("DRIVER_NOT_FOUND"));
    }

    /** driver-service fallando: 503 DRIVER_SERVICE_UNAVAILABLE y la orden queda sin conductor. */
    @Test
    void driverServiceFailureReturns503() throws Exception {
        String id = JsonPath.read(create().andReturn().getResponse().getContentAsString(), "$.id");

        assign(id, BROKEN)
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("DRIVER_SERVICE_UNAVAILABLE"));
        mvc.perform(get("/api/v1/orders/" + id).header("Authorization", bearer))
                .andExpect(jsonPath("$.driverId").isEmpty());
    }

    private ResultActions create() throws Exception {
        return mvc.perform(post("/api/v1/orders").header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"origin\": \"Av. Reforma 222, CDMX\", \"destination\": \"Puebla Centro\"}"));
    }

    private ResultActions assign(String orderId, String driverId) throws Exception {
        return mvc.perform(post("/api/v1/orders/" + orderId + "/assign").header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"driverId\": \"" + driverId + "\"}"));
    }

    private ResultActions changeStatus(String orderId, String status) throws Exception {
        return mvc.perform(patch("/api/v1/orders/" + orderId + "/status").header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\": \"" + status + "\"}"));
    }

    private static HttpServer startDriverService() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/api/v1/drivers/", exchange -> {
                RECEIVED_AUTHORIZATIONS.add(String.valueOf(exchange.getRequestHeaders().getFirst("Authorization")));
                String driverId = exchange.getRequestURI().getPath().substring("/api/v1/drivers/".length());
                Map.Entry<Integer, String> response = DRIVERS.getOrDefault(driverId, Map.entry(404, "{}"));
                byte[] body = response.getValue().getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(response.getKey(), body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
