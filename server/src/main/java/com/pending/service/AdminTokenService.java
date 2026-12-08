package com.pending.service;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;

@Service
public class AdminTokenService {

    private static final Duration ADMIN_TOKEN_LIFETIME = Duration.ofHours(8);
    private final SecretKey signingKey = Jwts.SIG.HS256.key().build();

    public String generateAdminToken(String username) {
        Instant issuedAt = Instant.now();
        return Jwts.builder()
                .subject(username)
                .claim("role", "ADMIN")
                .issuedAt(Date.from(issuedAt))
                .expiration(Date.from(issuedAt.plus(ADMIN_TOKEN_LIFETIME)))
                .signWith(signingKey)
                .compact();
    }

    public Optional<String> authenticatedUsername(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(signingKey)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            String subject = claims.getSubject();
            if ("ADMIN".equals(claims.get("role", String.class))
                    && claims.getExpiration() != null && subject != null && !subject.isBlank()) {
                return Optional.of(subject);
            }
        } catch (JwtException | IllegalArgumentException ignored) {
            // Invalid or expired tokens leave the request unauthenticated.
        }
        return Optional.empty();
    }
}
