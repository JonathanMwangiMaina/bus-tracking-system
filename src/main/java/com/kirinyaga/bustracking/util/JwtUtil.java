package com.kirinyaga.bustracking.util;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.util.Base64;
import java.util.Date;
import java.util.Optional;

public class JwtUtil {
    private static final Logger log = LoggerFactory.getLogger(JwtUtil.class);
    private static final long EXPIRATION_TIME = 86400000;
    private static final String ISSUER = "bus-tracking-system";
    private static volatile SecretKey signingKey;

    private JwtUtil() {}

    public static synchronized SecretKey getSigningKey() {
        if (signingKey != null) {
            return signingKey;
        }

        String secret = System.getenv("JWT_SECRET");
        String env = System.getenv().getOrDefault("ENV", "prod");

        if (secret == null || secret.isBlank()) {
            if ("dev".equalsIgnoreCase(env)) {
                log.warn("JWT_SECRET not set in dev mode; generating ephemeral key (NOT FOR PRODUCTION)");
                signingKey = Keys.secretKeyFor(io.jsonwebtoken.SignatureAlgorithm.HS256);
                return signingKey;
            }
            throw new IllegalStateException("JWT_SECRET environment variable is required in production");
        }

        byte[] keyBytes;
        try {
            keyBytes = Base64.getDecoder().decode(secret);
        } catch (IllegalArgumentException e) {
            keyBytes = secret.getBytes(StandardCharsets.UTF_8);
        }

        if (keyBytes.length < 32) {
            if ("dev".equalsIgnoreCase(env)) {
                log.warn("JWT_SECRET is shorter than 32 bytes; padding for dev (NOT FOR PRODUCTION)");
                byte[] padded = new byte[32];
                System.arraycopy(keyBytes, 0, padded, 0, Math.min(keyBytes.length, 32));
                keyBytes = padded;
            } else {
                throw new IllegalStateException("JWT_SECRET must be at least 32 bytes (256 bits) for HS256");
            }
        }

        signingKey = Keys.hmacShaKeyFor(keyBytes);
        log.info("JWT signing key initialized from environment");
        return signingKey;
    }

    public static String generateToken(long userId, String username, String role, String assignedBusId) {
        Date now = new Date();
        Date expiry = new Date(now.getTime() + EXPIRATION_TIME);

        return Jwts.builder()
                .setIssuer(ISSUER)
                .setSubject(String.valueOf(userId))
                .claim("username", username)
                .claim("role", role)
                .claim("assignedBusId", assignedBusId)
                .setIssuedAt(now)
                .setExpiration(expiry)
                .signWith(getSigningKey())
                .compact();
    }

    public static Optional<Jws<Claims>> parseToken(String token) {
        try {
            Jws<Claims> jws = Jwts.parserBuilder()
                    .setSigningKey(getSigningKey())
                    .requireIssuer(ISSUER)
                    .build()
                    .parseClaimsJws(token);
            return Optional.of(jws);
        } catch (Exception e) {
            log.debug("Token parsing failed: {}", e.getMessage());
            return Optional.empty();
        }
    }

    public static Optional<Claims> validateToken(String token) {
        return parseToken(token).map(Jws::getBody);
    }

    public static long getUserId(Claims claims) {
        return Long.parseLong(claims.getSubject());
    }

    public static String getUsername(Claims claims) {
        return claims.get("username", String.class);
    }

    public static String getRole(Claims claims) {
        return claims.get("role", String.class);
    }

    public static String getAssignedBusId(Claims claims) {
        return claims.get("assignedBusId", String.class);
    }

    public static boolean hasRole(Claims claims, String... roles) {
        String role = getRole(claims);
        if (role == null) return false;
        for (String r : roles) {
            if (r.equalsIgnoreCase(role)) return true;
        }
        return false;
    }

    public static boolean isAdmin(Claims claims) {
        return hasRole(claims, "ADMIN");
    }

    public static boolean isDriver(Claims claims) {
        return hasRole(claims, "DRIVER");
    }

    public static boolean isStudent(Claims claims) {
        return hasRole(claims, "STUDENT");
    }
}