package com.pase.attachment_service.client;

import com.pase.attachment_service.config.OrderServiceProperties;
import com.pase.attachment_service.exception.OrderServiceUnavailableException;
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
 * Tests de {@link OrderClient} contra un servidor HTTP real que simula order-service, para probar de verdad
 * el timeout, los reintentos y el circuit breaker.
 */
class OrderClientTest {

    private static final UUID ORDER_ID = UUID.fromString("3f1c2a9e-8b7d-4c6e-9a1b-2d3e4f5a6b7c");
    private static final UUID DRIVER_ID = UUID.fromString("9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d");

    private HttpServer server;
    private final AtomicInteger hits = new AtomicInteger();
    private final List<String> authorizations = new CopyOnWriteArrayList<>();
    /** Lo que responde el servidor simulado; cada test lo cambia. */
    private volatile Responder responder;
    private OrderClient client;

    @FunctionalInterface
    private interface Responder {
        void respond(HttpExchange exchange) throws IOException, InterruptedException;
    }

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.setExecutor(Executors.newCachedThreadPool());
        server.createContext("/api/v1/orders/", exchange -> {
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

    /** Una orden existente se devuelve con su estado y su conductor; los campos extra se ignoran. */
    @Test
    void returnsOrderWhenFound() {
        responder = json(200, """
                {"id":"%s","status":"IN_TRANSIT","origin":"A","destination":"B","driverId":"%s"}""".formatted(ORDER_ID, DRIVER_ID));

        assertThat(client.findById(ORDER_ID)).contains(new OrderInfo(ORDER_ID, "IN_TRANSIT", DRIVER_ID));
        assertThat(hits).hasValue(1);
    }

    /** Un 404 de order-service es "no existe": vacío, sin reintentos. */
    @Test
    void returnsEmptyOn404WithoutRetry() {
        responder = json(404, "{\"code\":\"ORDER_NOT_FOUND\"}");

        assertThat(client.findById(ORDER_ID)).isEmpty();
        assertThat(hits).hasValue(1);
    }

    /** Se reenvía el token de la petición en curso, porque order-service también exige JWT. */
    @Test
    void forwardsAuthorizationHeaderOfCurrentRequest() {
        MockHttpServletRequest incoming = new MockHttpServletRequest();
        incoming.addHeader("Authorization", "Bearer abc.def.ghi");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(incoming));
        responder = json(200, "{\"id\":\"%s\",\"status\":\"CREATED\"}".formatted(ORDER_ID));

        client.findById(ORDER_ID);

        assertThat(authorizations).containsExactly("Bearer abc.def.ghi");
    }

    /** Un 5xx se reintenta una vez y, si sigue fallando, es 503 (no 500). */
    @Test
    void retriesOnceOnServerErrorThenFailsAsUnavailable() {
        responder = json(500, "{}");

        assertThatThrownBy(() -> client.findById(ORDER_ID))
                .isInstanceOf(OrderServiceUnavailableException.class)
                .extracting("code").isEqualTo("ORDER_SERVICE_UNAVAILABLE");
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
                send(exchange, 200, "{\"id\":\"%s\",\"status\":\"CREATED\"}".formatted(ORDER_ID));
            }
        };

        assertThat(client.findById(ORDER_ID)).isPresent();
        assertThat(hits).hasValue(2);
    }

    /** Una respuesta más lenta que el timeout de 2 s cuenta como fallo: se reintenta y acaba en 503. */
    @Test
    void slowResponseTimesOut() {
        responder = exchange -> {
            Thread.sleep((OrderClient.TIMEOUT_SECONDS + 1) * 1000L);
            send(exchange, 200, "{}");
        };

        long start = System.nanoTime();
        assertThatThrownBy(() -> client.findById(ORDER_ID)).isInstanceOf(OrderServiceUnavailableException.class);
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;

        assertThat(hits).hasValue(2);
        assertThat(elapsedMs).isLessThan(2L * (OrderClient.TIMEOUT_SECONDS + 1) * 1000);
    }

    /** Con order-service caído (conexión rechazada) se responde 503. */
    @Test
    void connectionRefusedIsUnavailable() throws IOException {
        int freePort;
        try (ServerSocket socket = new ServerSocket(0)) {
            freePort = socket.getLocalPort();
        }
        OrderClient down = clientFor("http://localhost:" + freePort);

        assertThatThrownBy(() -> down.findById(ORDER_ID)).isInstanceOf(OrderServiceUnavailableException.class);
    }

    /** Tras varios fallos seguidos el circuito se abre y deja de llamar a order-service. */
    @Test
    void circuitOpensAfterRepeatedFailures() {
        responder = json(500, "{}");
        for (int i = 0; i < 3; i++) {
            assertThatThrownBy(() -> client.findById(ORDER_ID)).isInstanceOf(OrderServiceUnavailableException.class);
        }
        int hitsBeforeOpen = hits.get();

        assertThatThrownBy(() -> client.findById(ORDER_ID))
                .isInstanceOf(OrderServiceUnavailableException.class)
                .hasCauseInstanceOf(CallNotPermittedException.class);
        assertThat(hits).hasValue(hitsBeforeOpen);
    }

    private static OrderClient clientFor(String url) {
        return new OrderClient(RestClient.builder(), new OrderServiceProperties(url));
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
