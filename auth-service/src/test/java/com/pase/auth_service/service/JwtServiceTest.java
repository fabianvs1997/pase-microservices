package com.pase.auth_service.service;

import com.pase.auth_service.config.JwtProperties;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class JwtServiceTest {

    private static final String SECRET = "0123456789abcdef0123456789abcdef0123456789abcdef";
    private static final JwtProperties ONE_HOUR = new JwtProperties(SECRET, 3_600_000);

    private final JwtService jwtService = new JwtService(ONE_HOUR);

    @Test
    void generatedTokenRoundTripsSubjectAndRole() {
        String token = jwtService.generateToken("ana@example.com", "USER");

        Claims claims = jwtService.parse(token).orElseThrow();
        assertThat(claims.getSubject()).isEqualTo("ana@example.com");
        assertThat(claims.get(JwtService.ROLE_CLAIM, String.class)).isEqualTo("USER");
        assertThat(claims.getExpiration().toInstant())
                .isAfter(claims.getIssuedAt().toInstant().plus(Duration.ofMinutes(59)));
        assertThat(jwtService.getExpirationSeconds()).isEqualTo(3600);
    }

    @Test
    void expiredTokenIsRejected() {
        Clock twoHoursAgo = Clock.fixed(Instant.now().minus(Duration.ofHours(2)), ZoneOffset.UTC);
        String token = new JwtService(ONE_HOUR, twoHoursAgo).generateToken("ana@example.com", "USER");

        assertThat(jwtService.parse(token)).isEmpty();
    }

    @Test
    void tokenSignedWithAnotherKeyIsRejected() {
        JwtService other = new JwtService(new JwtProperties("another-secret-key-another-secret-key-0000", 3_600_000));
        String foreign = other.generateToken("ana@example.com", "ADMIN");

        assertThat(jwtService.parse(foreign)).isEmpty();
    }

    @Test
    void tamperedTokenIsRejected() {
        String token = jwtService.generateToken("ana@example.com", "USER");
        String[] parts = token.split("\\.");
        String tampered = parts[0] + "." + parts[1].substring(0, parts[1].length() - 2) + "xx." + parts[2];

        assertThat(jwtService.parse(tampered)).isEmpty();
    }

    @Test
    void garbageIsRejected() {
        assertThat(jwtService.parse("not-a-jwt")).isEmpty();
    }
}
