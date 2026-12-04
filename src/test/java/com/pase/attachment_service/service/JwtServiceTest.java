package com.pase.attachment_service.service;

import com.pase.attachment_service.config.JwtProperties;
import com.pase.attachment_service.support.TestTokens;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static com.pase.attachment_service.support.TestTokens.SECRET;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests unitarios de {@link JwtService}: verificación de tokens HS256 emitidos por auth-service.
 */
class JwtServiceTest {

    private final JwtService jwtService = new JwtService(new JwtProperties(SECRET));

    /** Un token válido de auth-service se acepta y conserva el subject y el rol. */
    @Test
    void validTokenIsAccepted() {
        Claims claims = jwtService.parse(TestTokens.valid("ana@example.com", "USER")).orElseThrow();

        assertThat(claims.getSubject()).isEqualTo("ana@example.com");
        assertThat(claims.get(JwtService.ROLE_CLAIM, String.class)).isEqualTo("USER");
    }

    /** Un token caducado se rechaza. */
    @Test
    void expiredTokenIsRejected() {
        String token = TestTokens.token(SECRET, JwtService.ISSUER, "ana@example.com", "USER",
                Instant.now().minus(Duration.ofHours(2)), Duration.ofHours(1));

        assertThat(jwtService.parse(token)).isEmpty();
    }

    /** Un token firmado con otro secreto se rechaza. */
    @Test
    void tokenSignedWithAnotherKeyIsRejected() {
        String token = TestTokens.token("another-secret-key-another-secret-key-0000", JwtService.ISSUER,
                "ana@example.com", "ADMIN", Instant.now(), Duration.ofHours(1));

        assertThat(jwtService.parse(token)).isEmpty();
    }

    /** Un token con la firma correcta pero de otro issuer se rechaza. */
    @Test
    void tokenFromAnotherIssuerIsRejected() {
        String token = TestTokens.token(SECRET, "transport-orders-api", "ana@example.com", "USER",
                Instant.now(), Duration.ofHours(1));

        assertThat(jwtService.parse(token)).isEmpty();
    }

    /** Un token con el contenido modificado se rechaza porque la firma ya no coincide. */
    @Test
    void tamperedTokenIsRejected() {
        String[] parts = TestTokens.valid("ana@example.com", "USER").split("\\.");
        String tampered = parts[0] + "." + parts[1].substring(0, parts[1].length() - 2) + "xx." + parts[2];

        assertThat(jwtService.parse(tampered)).isEmpty();
    }

    /** Un texto que no es un JWT se rechaza sin lanzar excepción. */
    @Test
    void garbageIsRejected() {
        assertThat(jwtService.parse("not-a-jwt")).isEmpty();
    }
}
