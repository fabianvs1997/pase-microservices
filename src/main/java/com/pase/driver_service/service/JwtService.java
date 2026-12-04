package com.pase.driver_service.service;

import com.pase.driver_service.config.JwtProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;
import java.util.UUID;

/**
 * Emite y verifica tokens de acceso firmados con HS256.
 *
 * <p>En este servicio solo se usa {@link #parse(String)} en producción: el servicio valida los tokens que
 * emite auth-service (por ahora, el monolito). {@link #generateToken(String, String)} se mantiene porque
 * los tests de seguridad crean sus tokens con él, y porque auth-service reutiliza esta misma clase para
 * emitirlos.
 */
@Service
public class JwtService {

    /** Claim del token que lleva el rol del usuario. */
    public static final String ROLE_CLAIM = "role";
    private static final String ISSUER = "transport-orders-api";

    private final SecretKey key;
    private final long expirationMs;
    private final Clock clock;

    /** @param properties secreto y duración de los tokens */
    @Autowired
    public JwtService(JwtProperties properties) {
        this(properties, Clock.systemUTC());
    }

    /** Constructor con reloj inyectable, para probar tokens caducados en los tests. */
    JwtService(JwtProperties properties, Clock clock) {
        this.key = Keys.hmacShaKeyFor(properties.secret().getBytes(StandardCharsets.UTF_8));
        this.expirationMs = properties.expirationMs();
        this.clock = clock;
    }

    /**
     * Genera un token firmado.
     *
     * @param subject identificador del usuario (normalmente su e-mail)
     * @param role    rol del usuario, por ejemplo {@code USER}
     * @return el token JWT compacto
     */
    public String generateToken(String subject, String role) {
        Instant now = clock.instant();
        return Jwts.builder()
                .id(UUID.randomUUID().toString())
                .issuer(ISSUER)
                .subject(subject)
                .claim(ROLE_CLAIM, role)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusMillis(expirationMs)))
                .signWith(key, Jwts.SIG.HS256)
                .compact();
    }

    /**
     * Verifica un token.
     *
     * @param token token JWT compacto
     * @return los claims verificados, o vacío si el token está mal formado, manipulado, caducado
     *         o lo emitió otro issuer
     */
    public Optional<Claims> parse(String token) {
        try {
            return Optional.of(Jwts.parser()
                    .verifyWith(key)
                    .requireIssuer(ISSUER)
                    .clock(() -> Date.from(clock.instant()))
                    .build()
                    .parseSignedClaims(token)
                    .getPayload());
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /** @return la duración de los tokens en segundos */
    public long getExpirationSeconds() {
        return expirationMs / 1000;
    }
}
