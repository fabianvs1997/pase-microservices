package com.pase.attachment_service.security;

import com.pase.attachment_service.client.OrderClient;
import com.pase.attachment_service.client.OrderInfo;
import com.pase.attachment_service.service.JwtService;
import com.pase.attachment_service.support.PostgresContainerConfig;
import com.pase.attachment_service.support.TestTokens;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.hamcrest.Matchers.matchesPattern;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Contexto completo de la aplicación + PostgreSQL real: comprueba la cadena de seguridad de punta a punta.
 * order-service está simulado: toda orden existe y no tiene adjuntos.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresContainerConfig.class)
@ActiveProfiles("test")
class SecurityIntegrationTest {

    private static final UUID ORDER_ID = UUID.randomUUID();
    private static final String PROTECTED = "/api/v1/orders/" + ORDER_ID + "/attachments";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private OrderClient orderClient;

    @BeforeEach
    void orderExists() {
        when(orderClient.findById(any())).thenReturn(Optional.of(new OrderInfo(ORDER_ID, "CREATED", null)));
    }

    /** Sin token, un endpoint protegido responde 401 en problem+json con {@code WWW-Authenticate: Bearer}. */
    @Test
    void protectedEndpointWithoutTokenReturns401Problem() throws Exception {
        mvc.perform(get(PROTECTED))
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
        mvc.perform(get(PROTECTED).header("X-Request-Id", "client-correlation-42"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("X-Request-Id", "client-correlation-42"))
                .andExpect(jsonPath("$.traceId").value("client-correlation-42"));
    }

    /** Un {@code X-Request-Id} inseguro se sustituye por un UUID generado. */
    @Test
    void unsafeRequestIdIsReplacedWithGeneratedOne() throws Exception {
        mvc.perform(get(PROTECTED).header("X-Request-Id", "evil value; level=ERROR injected"))
                .andExpect(header().string("X-Request-Id", matchesPattern("[0-9a-f-]{36}")))
                .andExpect(jsonPath("$.traceId", matchesPattern("[0-9a-f-]{36}")));
    }

    /** Con un token válido de auth-service, el endpoint protegido responde 200. */
    @Test
    void protectedEndpointWithValidTokenReturns200() throws Exception {
        mvc.perform(get(PROTECTED).header("Authorization", "Bearer " + TestTokens.valid("tester@local", "USER")))
                .andExpect(status().isOk());
    }

    /** Un token caducado responde 401 indicando que el token no es válido o ha caducado. */
    @Test
    void expiredTokenReturns401() throws Exception {
        String expired = TestTokens.token(TestTokens.SECRET, JwtService.ISSUER, "someone@example.com", "USER",
                Instant.now().minus(Duration.ofHours(2)), Duration.ofHours(1));

        mvc.perform(get(PROTECTED).header("Authorization", "Bearer " + expired))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("El token de acceso no es válido o ha caducado"));
    }

    /** Un token firmado con otro secreto responde 401. */
    @Test
    void tokenSignedWithForeignKeyReturns401() throws Exception {
        String forged = TestTokens.token("forged-secret-forged-secret-forged-secret!!", JwtService.ISSUER,
                "admin@example.com", "ADMIN", Instant.now(), Duration.ofHours(1));

        mvc.perform(get(PROTECTED).header("Authorization", "Bearer " + forged))
                .andExpect(status().isUnauthorized());
    }

    /** La salud, la especificación OpenAPI y Swagger UI son públicas. */
    @Test
    void healthAndApiDocsArePublic() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
                .andExpect(jsonPath("$.security[0].bearerAuth").isArray());
        mvc.perform(get("/swagger-ui.html")).andExpect(status().is3xxRedirection());
    }
}
