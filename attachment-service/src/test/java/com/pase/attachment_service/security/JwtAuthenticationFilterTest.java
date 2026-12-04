package com.pase.attachment_service.security;

import com.pase.attachment_service.config.JwtProperties;
import com.pase.attachment_service.service.JwtService;
import com.pase.attachment_service.support.TestTokens;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests unitarios de {@link JwtAuthenticationFilter}: qué queda en el contexto de seguridad según la cabecera.
 */
class JwtAuthenticationFilterTest {

    private final JwtAuthenticationFilter filter =
            new JwtAuthenticationFilter(new JwtService(new JwtProperties(TestTokens.SECRET)));

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    /** Un token válido autentica al usuario con su rol como {@code ROLE_<rol>} y la cadena continúa. */
    @Test
    void validTokenAuthenticatesUser() throws Exception {
        MockFilterChain chain = filter(bearer(TestTokens.valid("ana@example.com", "USER")));

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        assertThat(auth.getName()).isEqualTo("ana@example.com");
        assertThat(auth.getAuthorities()).extracting(GrantedAuthority::getAuthority).containsExactly("ROLE_USER");
        assertThat(chain.getRequest()).isNotNull();
    }

    /** Un token sin claim de rol autentica sin autoridades. */
    @Test
    void tokenWithoutRoleAuthenticatesWithoutAuthorities() throws Exception {
        filter(bearer(TestTokens.token(TestTokens.SECRET, JwtService.ISSUER, "ana@example.com", null,
                Instant.now(), Duration.ofHours(1))));

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        assertThat(auth.getName()).isEqualTo("ana@example.com");
        assertThat(auth.getAuthorities()).isEmpty();
    }

    /** Un token inválido no autentica y deja el motivo para la respuesta 401; la cadena continúa. */
    @Test
    void invalidTokenLeavesReasonAndDoesNotAuthenticate() throws Exception {
        MockHttpServletRequest request = bearer("not-a-jwt");
        MockFilterChain chain = filter(request);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(request.getAttribute(JwtAuthenticationFilter.AUTH_ERROR_ATTRIBUTE))
                .isEqualTo("El token de acceso no es válido o ha caducado");
        assertThat(chain.getRequest()).isNotNull();
    }

    /** Sin cabecera, o con otro esquema que no es Bearer, no se hace nada. */
    @Test
    void requestWithoutBearerIsIgnored() throws Exception {
        MockHttpServletRequest basic = new MockHttpServletRequest("GET", "/api/v1/orders/1/attachments");
        basic.addHeader("Authorization", "Basic dXNlcjpwYXNz");

        filter(new MockHttpServletRequest("GET", "/api/v1/orders/1/attachments"));
        filter(basic);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(basic.getAttribute(JwtAuthenticationFilter.AUTH_ERROR_ATTRIBUTE)).isNull();
    }

    private static MockHttpServletRequest bearer(String token) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/orders/1/attachments");
        request.addHeader("Authorization", "Bearer " + token);
        return request;
    }

    private MockFilterChain filter(MockHttpServletRequest request) throws Exception {
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, new MockHttpServletResponse(), chain);
        return chain;
    }
}
