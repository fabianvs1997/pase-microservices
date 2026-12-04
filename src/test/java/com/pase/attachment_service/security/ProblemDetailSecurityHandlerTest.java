package com.pase.attachment_service.security;

import org.junit.jupiter.api.Test;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.json.ProblemDetailJacksonMixin;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests unitarios de {@link ProblemDetailSecurityHandler}: formato de las respuestas 401 y 403.
 */
class ProblemDetailSecurityHandlerTest {

    /** Como el de Spring Boot: el mixin pone las propiedades extra (code, traceId...) en la raíz del JSON. */
    private final JsonMapper jsonMapper = JsonMapper.builder()
            .addMixIn(ProblemDetail.class, ProblemDetailJacksonMixin.class)
            .build();
    private final ProblemDetailSecurityHandler handler = new ProblemDetailSecurityHandler(jsonMapper);

    /** Sin token: 401 problem+json, cabecera {@code WWW-Authenticate: Bearer} y mensaje genérico. */
    @Test
    void missingTokenGives401() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/orders/1/attachments");
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.commence(request, response, new InsufficientAuthenticationException("sin token"));

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getHeader("WWW-Authenticate")).isEqualTo("Bearer");
        assertThat(response.getContentType()).isEqualTo("application/problem+json");
        JsonNode body = jsonMapper.readTree(response.getContentAsString());
        assertThat(body.get("code").asString()).isEqualTo("UNAUTHORIZED");
        assertThat(body.get("type").asString()).isEqualTo("urn:problem-type:transport-orders:unauthorized");
        assertThat(body.get("instance").asString()).isEqualTo("/api/v1/orders/1/attachments");
        assertThat(body.get("detail").asString()).isEqualTo("Se requiere autenticación para acceder a este recurso");
        assertThat(body.has("timestamp")).isTrue();
    }

    /** Token rechazado por el filtro: el detalle del 401 dice por qué. */
    @Test
    void rejectedTokenExplainsReason() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/orders/1/attachments");
        request.setAttribute(JwtAuthenticationFilter.AUTH_ERROR_ATTRIBUTE, "El token de acceso no es válido o ha caducado");
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.commence(request, response, new InsufficientAuthenticationException("token inválido"));

        assertThat(jsonMapper.readTree(response.getContentAsString()).get("detail").asString())
                .isEqualTo("El token de acceso no es válido o ha caducado");
    }

    /** Sin permiso: 403 problem+json con código FORBIDDEN. */
    @Test
    void accessDeniedGives403() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.handle(new MockHttpServletRequest("POST", "/api/v1/orders/1/attachments"), response,
                new AccessDeniedException("denegado"));

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentType()).isEqualTo("application/problem+json");
        assertThat(jsonMapper.readTree(response.getContentAsString()).get("code").asString()).isEqualTo("FORBIDDEN");
    }
}
