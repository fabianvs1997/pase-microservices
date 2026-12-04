package com.pase.driver_service.security;

import com.pase.driver_service.config.JwtProperties;
import com.pase.driver_service.service.JwtService;
import com.pase.driver_service.support.PostgresContainerConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.lang.reflect.Constructor;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Contexto completo de la aplicación + PostgreSQL real: comprueba la cadena de seguridad de punta a punta.
 * A diferencia del monolito, aquí no hay login: los tokens se crean directamente con el bean
 * {@link JwtService} (la misma clase con la que auth-service los emite).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresContainerConfig.class)
@ActiveProfiles("test")
class SecurityIntegrationTest {

    private static final String DRIVERS = "/api/v1/drivers";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private JwtProperties jwtProperties;

    /** Sin token, un endpoint protegido responde 401 en problem+json con {@code WWW-Authenticate: Bearer}. */
    @Test
    void protectedEndpointWithoutTokenReturns401Problem() throws Exception {
        mvc.perform(get(DRIVERS))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(header().string("WWW-Authenticate", "Bearer"))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.detail").value("Se requiere autenticación para acceder a este recurso"))
                .andExpect(jsonPath("$.type").value("urn:problem-type:transport-orders:unauthorized"));
    }

    /** El 401 lleva como {@code traceId} el {@code X-Request-Id} que envió el cliente. */
    @Test
    void errorResponsesCarryTheCallersRequestIdAsTraceId() throws Exception {
        mvc.perform(get(DRIVERS).header("X-Request-Id", "client-correlation-42"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("X-Request-Id", "client-correlation-42"))
                .andExpect(jsonPath("$.traceId").value("client-correlation-42"));
    }

    /** Un {@code X-Request-Id} inseguro se sustituye por un UUID generado. */
    @Test
    void unsafeRequestIdIsReplacedWithGeneratedOne() throws Exception {
        mvc.perform(get(DRIVERS).header("X-Request-Id", "evil value; level=ERROR injected"))
                .andExpect(header().string("X-Request-Id", matchesPattern("[0-9a-f-]{36}")))
                .andExpect(jsonPath("$.traceId", matchesPattern("[0-9a-f-]{36}")));
    }

    /** Con un token válido, el endpoint protegido responde 200. */
    @Test
    void protectedEndpointWithValidTokenReturns200() throws Exception {
        String token = jwtService.generateToken("tester@local", "USER");

        mvc.perform(get(DRIVERS).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    /** Un token caducado responde 401 indicando que el token no es válido o ha caducado. */
    @Test
    void expiredTokenReturns401() throws Exception {
        String expired = jwtServiceAt(Instant.now().minus(Duration.ofHours(2)))
                .generateToken("someone@example.com", "USER");

        mvc.perform(get(DRIVERS).header("Authorization", "Bearer " + expired))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("El token de acceso no es válido o ha caducado"));
    }

    /** Un token firmado con otro secreto responde 401. */
    @Test
    void tokenSignedWithForeignKeyReturns401() throws Exception {
        String forged = new JwtService(new JwtProperties("forged-secret-forged-secret-forged-secret!!", 60_000))
                .generateToken("admin@example.com", "ADMIN");

        mvc.perform(get(DRIVERS).header("Authorization", "Bearer " + forged))
                .andExpect(status().isUnauthorized());
    }

    /** La salud y la especificación OpenAPI son públicas. */
    @Test
    void healthAndApiDocsArePublic() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
    }

    /** {@link JwtService} con la clave real de la aplicación pero con un reloj fijado en el pasado. */
    private JwtService jwtServiceAt(Instant instant) throws Exception {
        Constructor<JwtService> constructor = JwtService.class.getDeclaredConstructor(JwtProperties.class, Clock.class);
        constructor.setAccessible(true);
        return constructor.newInstance(jwtProperties, Clock.fixed(instant, ZoneOffset.UTC));
    }
}
