package com.bishe.resume.config;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Date;

@Slf4j
@Component
public class JwtUtil {
    private static final String DEFAULT_DEV_SECRET = "dev-only-local-jwt-secret-please-override-in-env";

    private final SecretKey key;
    private final long expireHours;

    public JwtUtil(
            @Value("${app.jwt.secret}") String secret,
            @Value("${app.jwt.expire-hours:72}") long expireHours,
            Environment env) {
        byte[] bytes = secret == null ? new byte[0] : secret.getBytes(StandardCharsets.UTF_8);
        boolean isProd = env != null && Arrays.stream(env.getActiveProfiles())
                .anyMatch(p -> "prod".equalsIgnoreCase(p) || "production".equalsIgnoreCase(p));
        if (bytes.length < 32) {
            throw new IllegalStateException("JWT_SECRET length must be at least 32 bytes for HS256 security");
        }
        if (DEFAULT_DEV_SECRET.equals(secret)) {
            if (isProd) {
                throw new IllegalStateException("Refusing to start in prod profile with default dev JWT_SECRET");
            }
            log.warn("Using default development JWT_SECRET — override JWT_SECRET in .env before production deployment");
        }
        this.key = Keys.hmacShaKeyFor(bytes);
        this.expireHours = expireHours;
    }

    public String generateToken(CurrentUser user) {
        Instant now = Instant.now();
        var builder = Jwts.builder()
                .subject(String.valueOf(user.getUserId()))
                .claim("username", user.getUsername())
                .claim("role", user.getRole())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(expireHours, ChronoUnit.HOURS)));
        if (user.getCompanyId() != null) {
            builder.claim("companyId", user.getCompanyId());
        }
        return builder.signWith(key).compact();
    }

    public CurrentUser parseToken(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(token)
                .getPayload();
        Long userId = Long.parseLong(claims.getSubject());
        String username = claims.get("username", String.class);
        String role = claims.get("role", String.class);
        Object cid = claims.get("companyId");
        Long companyId = cid == null ? null : Long.parseLong(String.valueOf(cid));
        return new CurrentUser(userId, username, role, companyId);
    }
}
