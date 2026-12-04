package com.pase.attachment_service.service;

import com.pase.attachment_service.config.JwtProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * Verifica los tokens de acceso HS256 que emite auth-service. Este servicio nunca emite tokens.
 */
@Service
public class JwtService {

    /** Claim del token que lleva el rol del usuario. */
    public static final String ROLE_CLAIM = "role";
    /** Issuer con el que auth-service firma sus tokens; cualquier otro se rechaza. */
    public static final String ISSUER = "auth-service";

    private final SecretKey key;

    /** @param properties secreto compartido con auth-service */
    public JwtService(JwtProperties properties) {
        this.key = Keys.hmacShaKeyFor(properties.secret().getBytes(StandardCharsets.UTF_8));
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
                    .build()
                    .parseSignedClaims(token)
                    .getPayload());
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
