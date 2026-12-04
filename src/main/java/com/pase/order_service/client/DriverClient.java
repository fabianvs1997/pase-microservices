package com.pase.order_service.client;

import com.pase.order_service.config.DriverServiceProperties;
import com.pase.order_service.exception.DriverServiceUnavailableException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Cliente de {@code GET /api/v1/drivers/{id}} de driver-service.
 *
 * <p>Resiliencia: cada intento tiene un timeout de {@value #TIMEOUT_SECONDS} s (conexión y lectura); si falla por
 * red, timeout o 5xx se reintenta una vez; y un circuit breaker deja de llamar durante un tiempo si driver-service
 * falla de forma repetida. Cualquiera de esos fallos acaba en {@link DriverServiceUnavailableException} (503),
 * nunca en un 500.
 *
 * <p>driver-service exige JWT, así que se reenvía la cabecera {@code Authorization} de la petición en curso:
 * los dos servicios validan el mismo token de auth-service.
 */
@Component
public class DriverClient {

    static final int TIMEOUT_SECONDS = 2;
    private static final Logger log = LoggerFactory.getLogger(DriverClient.class);
    private static final String NAME = "driver-service";

    private final RestClient restClient;
    private final CircuitBreaker circuitBreaker;
    private final Retry retry;

    /**
     * @param builder    constructor de RestClient configurado por Spring Boot
     * @param properties URL de driver-service
     */
    public DriverClient(RestClient.Builder builder, DriverServiceProperties properties) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(TIMEOUT_SECONDS));
        requestFactory.setReadTimeout(Duration.ofSeconds(TIMEOUT_SECONDS));
        this.restClient = builder.baseUrl(properties.url()).requestFactory(requestFactory).build();

        // Se abre si al menos la mitad de las últimas 10 llamadas fallan (con un mínimo de 5) y,
        // tras 30 s, deja pasar unas pocas de prueba antes de cerrarse otra vez.
        this.circuitBreaker = CircuitBreaker.of(NAME, CircuitBreakerConfig.custom()
                .slidingWindowSize(10)
                .minimumNumberOfCalls(5)
                .failureRateThreshold(50)
                .waitDurationInOpenState(Duration.ofSeconds(30))
                .build());
        // Un reintento (2 intentos en total), solo para fallos transitorios. Un 404 no es un fallo y no se
        // reintenta; con el circuito abierto tampoco.
        this.retry = Retry.of(NAME, RetryConfig.custom()
                .maxAttempts(2)
                .waitDuration(Duration.ofMillis(200))
                .retryExceptions(ResourceAccessException.class, HttpServerErrorException.class)
                .build());
    }

    /**
     * Busca un conductor, esté activo o no.
     *
     * @param driverId id del conductor
     * @return el conductor, o vacío si driver-service responde 404
     * @throws DriverServiceUnavailableException si driver-service no responde a tiempo, falla o el circuito
     *                                           está abierto
     */
    public Optional<DriverInfo> findById(UUID driverId) {
        String authorization = currentAuthorization();
        Supplier<Optional<DriverInfo>> call = Retry.decorateSupplier(retry,
                CircuitBreaker.decorateSupplier(circuitBreaker, () -> fetch(driverId, authorization)));
        try {
            return call.get();
        } catch (CallNotPermittedException e) {
            log.warn("Circuito de driver-service abierto; no se llama driverId={}", driverId);
            throw new DriverServiceUnavailableException("driver-service no está disponible", e);
        } catch (RestClientException e) {
            log.warn("Fallo al consultar driver-service driverId={} error={}", driverId, e.getMessage());
            throw new DriverServiceUnavailableException("driver-service no está disponible", e);
        }
    }

    private Optional<DriverInfo> fetch(UUID driverId, String authorization) {
        try {
            return Optional.ofNullable(restClient.get()
                    .uri("/api/v1/drivers/{id}", driverId)
                    .headers(headers -> {
                        if (authorization != null) {
                            headers.set(HttpHeaders.AUTHORIZATION, authorization);
                        }
                    })
                    .retrieve()
                    .body(DriverInfo.class));
        } catch (HttpClientErrorException.NotFound e) {
            return Optional.empty();
        }
    }

    /** @return la cabecera {@code Authorization} de la petición HTTP en curso, o {@code null} si no hay */
    private static String currentAuthorization() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            HttpServletRequest request = attributes.getRequest();
            return request.getHeader(HttpHeaders.AUTHORIZATION);
        }
        return null;
    }
}
