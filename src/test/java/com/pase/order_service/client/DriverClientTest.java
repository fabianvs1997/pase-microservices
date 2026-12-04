package com.pase.order_service.client;

import com.pase.order_service.config.DriverServiceProperties;
import com.pase.order_service.exception.DriverServiceUnavailableException;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.client.RestClient;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests de {@link DriverClient} contra un servidor HTTP real que simula driver-service, para probar de verdad
 * el timeout, los reintentos y el circuit breaker.
 */
class DriverClientTest {

    private static final UUID DRIVER_ID = UUID.fromString("3f1c2a9e-8b7d-4c6e-9a1b-2d3e4f5a6b7c");

    private HttpServer server;
    private final AtomicInteger hits = new AtomicInteger();
    private final List<String> authorizations = new CopyOnWriteArrayList<>();
    /** Lo que responde el servidor simulado; cada test lo cambia. */
    private volatile Responder responder;
    private DriverClient client;

    @FunctionalInterface
    private interface Responder {
        void respond(HttpExchange exchange) throws IOException, InterruptedException;
    }

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.setExecutor(Executors.newCachedThreadPool());
        server.createContext("/api/v1/drivers/", exchange -> {
            hits.incrementAndGet();
            authorizations.add(String.valueOf(exchange.getRequestHeaders().getFirst("Authorization")));
            try {
                responder.respond(exchange);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                exchange.close();
            }
        });
        server.start();
        client = clientFor("http://localhost:" + server.getAddress().getPort());
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
        RequestContextHolder.resetRequestAttributes();
    }

    /** Un conductor existente se devuelve con su nombre y su estado; los campos extra se ignoran. */
    @Test
    void returnsDriverWhenFound() {
        responder = json(200, """
                {"id":"%s","name":"Ana Pérez","licenseNumber":"LIC-1001","active":false}""".formatted(DRIVER_ID));

        assertThat(client.findById(DRIVER_ID)).contains(new DriverInfo(DRIVER_ID, "Ana Pérez", false));
        assertThat(hits).hasValue(1);
    }

    /** Un 404 de driver-service es "no existe": vacío, sin reintentos. */
    @Test
    void returnsEmptyOn404WithoutRetry() {
        responder = json(404, "{\"code\":\"DRIVER_NOT_FOUND\"}");

        assertThat(client.findById(DRIVER_ID)).isEmpty();
        assertThat(hits).hasValue(1);
    }

    /** Se reenvía el token de la petición en curso, porque driver-service también exige JWT. */
    @Test
    void forwardsAuthorizationHeaderOfCurrentRequest() {
        MockHttpServletRequest incoming = new MockHttpServletRequest();
        incoming.addHeader("Authorization", "Bearer abc.def.ghi");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(incoming));
        responder = json(200, "{\"id\":\"%s\",\"name\":\"Ana\",\"active\":true}".formatted(DRIVER_ID));

        client.findById(DRIVER_ID);

        assertThat(authorizations).containsExactly("Bearer abc.def.ghi");
    }

    /** Un 5xx se reintenta una vez y, si sigue fallando, es 503 (no 500). */
    @Test
    void retriesOnceOnServerErrorThenFailsAsUnavailable() {
        responder = json(500, "{}");

        assertThatThrownBy(() -> client.findById(DRIVER_ID))
                .isInstanceOf(DriverServiceUnavailableException.class)
                .extracting("code").isEqualTo("DRIVER_SERVICE_UNAVAILABLE");
        assertThat(hits).hasValue(2);
    }

    /** Si el reintento sale bien, el fallo transitorio no llega al cliente. */
    @Test
    void transientFailureIsHiddenByRetry() {
        AtomicInteger calls = new AtomicInteger();
        responder = exchange -> {
            if (calls.incrementAndGet() == 1) {
                send(exchange, 503, "{}");
            } else {
                send(exchange, 200, "{\"id\":\"%s\",\"name\":\"Ana\",\"active\":true}".formatted(DRIVER_ID));
            }
        };

        assertThat(client.findById(DRIVER_ID)).isPresent();
        assertThat(hits).hasValue(2);
    }

    /** Una respuesta más lenta que el timeout de 2 s cuenta como fallo: se reintenta y acaba en 503. */
    @Test
    void slowResponseTimesOut() {
        responder = exchange -> {
            Thread.sleep((DriverClient.TIMEOUT_SECONDS + 1) * 1000L);
            send(exchange, 200, "{}");
        };

        long start = System.nanoTime();
        assertThatThrownBy(() -> client.findById(DRIVER_ID)).isInstanceOf(DriverServiceUnavailableException.class);
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;

        assertThat(hits).hasValue(2);
        assertThat(elapsedMs).isLessThan(2L * (DriverClient.TIMEOUT_SECONDS + 1) * 1000);
    }

    /** Con driver-service caído (conexión rechazada) se responde 503. */
    @Test
    void connectionRefusedIsUnavailable() throws IOException {
        int freePort;
        try (ServerSocket socket = new ServerSocket(0)) {
            freePort = socket.getLocalPort();
        }
        DriverClient down = clientFor("http://localhost:" + freePort);

        assertThatThrownBy(() -> down.findById(DRIVER_ID)).isInstanceOf(DriverServiceUnavailableException.class);
    }

    /** Tras varios fallos seguidos el circuito se abre y deja de llamar a driver-service. */
    @Test
    void circuitOpensAfterRepeatedFailures() {
        responder = json(500, "{}");
        for (int i = 0; i < 3; i++) {
            assertThatThrownBy(() -> client.findById(DRIVER_ID)).isInstanceOf(DriverServiceUnavailableException.class);
        }
        int hitsBeforeOpen = hits.get();

        assertThatThrownBy(() -> client.findById(DRIVER_ID))
                .isInstanceOf(DriverServiceUnavailableException.class)
                .hasCauseInstanceOf(CallNotPermittedException.class);
        assertThat(hits).hasValue(hitsBeforeOpen);
    }

    private static DriverClient clientFor(String url) {
        return new DriverClient(RestClient.builder(), new DriverServiceProperties(url));
    }

    private static Responder json(int status, String body) {
        return exchange -> send(exchange, status, body);
    }

    private static void send(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }
}
