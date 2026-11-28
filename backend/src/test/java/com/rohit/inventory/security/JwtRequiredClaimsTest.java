package com.rohit.inventory.security;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class JwtRequiredClaimsTest {
    private static final String SECRET = "test-only-secret-with-at-least-thirty-two-bytes";
    private final JwtService service = new JwtService(SECRET, 3600, "test-issuer");

    @Test void rejectsSignedTokenWithoutExpiration() {
        var token = Jwts.builder().subject("admin@example.com").issuer("test-issuer")
            .claim("userId", UUID.randomUUID().toString()).issuedAt(new Date())
            .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8))).compact();
        assertThatThrownBy(() -> service.parse(token)).isInstanceOf(JwtException.class);
    }

    @Test void rejectsExpiredToken() {
        var token = Jwts.builder().subject("admin@example.com").issuer("test-issuer")
            .claim("userId", UUID.randomUUID().toString())
            .issuedAt(Date.from(Instant.now().minusSeconds(120)))
            .expiration(Date.from(Instant.now().minusSeconds(60)))
            .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8))).compact();
        assertThatThrownBy(() -> service.parse(token)).isInstanceOf(JwtException.class);
    }
}
