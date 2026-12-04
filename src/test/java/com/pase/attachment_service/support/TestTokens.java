package com.pase.attachment_service.support;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;

/**
 * Emite tokens para los tests, con el mismo formato que auth-service. Este servicio no emite tokens en
 * producción, así que la generación vive solo aquí.
 */
public final class TestTokens {

    /** El mismo secreto que {@code application-test.yaml}. */
    public static final String SECRET = "test-only-secret-para-tests-attachment-service-001";

    private TestTokens() {
    }

    /** @return un token válido de auth-service durante una hora, con el rol indicado */
    public static String valid(String subject, String role) {
        return token(SECRET, "auth-service", subject, role, Instant.now(), Duration.ofHours(1));
    }

    /**
     * @param secret   secreto con el que se firma
     * @param issuer   issuer del token
     * @param subject  usuario
     * @param role     rol, o {@code null} para no incluir el claim
     * @param issuedAt momento de emisión
     * @param ttl      duración
     * @return el token JWT compacto firmado con HS256
     */
    public static String token(String secret, String issuer, String subject, String role,
                               Instant issuedAt, Duration ttl) {
        var builder = Jwts.builder()
                .issuer(issuer)
                .subject(subject)
                .issuedAt(Date.from(issuedAt))
                .expiration(Date.from(issuedAt.plus(ttl)))
                .signWith(Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8)), Jwts.SIG.HS256);
        if (role != null) {
            builder.claim("role", role);
        }
        return builder.compact();
    }
}
