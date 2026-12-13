package com.epam_final_project.common.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import javax.crypto.SecretKey;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Issues and parses the JWTs of both services. Registered by {@link CommonSecurityAutoConfiguration}
 * from the {@code app.jwt.*} properties (a service may define its own bean instead).
 */
public class JwtService {

    /** Service tokens are minted per request, so they only need to outlive one call (plus retries). */
    public static final long DEFAULT_SERVICE_TOKEN_EXPIRATION_MS = 60_000L;

    private final SecretKey secretKey;
    private final long expirationMs;
    private final long refreshExpirationMs;
    private final long serviceTokenExpirationMs;

    public JwtService(String secret, long expirationMs, long refreshExpirationMs) {
        this(secret, expirationMs, refreshExpirationMs, DEFAULT_SERVICE_TOKEN_EXPIRATION_MS);
    }

    public JwtService(String secret, long expirationMs, long refreshExpirationMs, long serviceTokenExpirationMs) {
        this.secretKey = Keys.hmacShaKeyFor(secret.getBytes());
        this.expirationMs = expirationMs;
        this.refreshExpirationMs = refreshExpirationMs;
        this.serviceTokenExpirationMs = serviceTokenExpirationMs;
    }

    public String generateToken(UserDetails userDetails) {
        List<String> authorities = userDetails.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toList());

        String userType = "USER";
        if (userDetails instanceof GymUserDetails gymUserDetails) {
            userType = gymUserDetails.getUserType().name();
        }

        return Jwts.builder()
                .id(newTokenId())
                .subject(userDetails.getUsername())
                .claim("authorities", authorities)
                .claim("userType", userType)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + expirationMs))
                .signWith(secretKey, Jwts.SIG.HS256)
                .compact();
    }

    public String generateRefreshToken(UserDetails userDetails) {
        return Jwts.builder()
                // Unique jti: without it, two refresh tokens minted for the same user in the same second
                // are byte-identical, and their hashes collide on refresh_tokens.token_hash (unique).
                .id(newTokenId())
                .subject(userDetails.getUsername())
                .claim("tokenType", "refresh")
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + refreshExpirationMs))
                .signWith(secretKey, Jwts.SIG.HS256)
                .compact();
    }

    public String extractUsername(String token) {
        return extractAllClaims(token).getSubject();
    }

    /** The token's {@code jti}, or {@code null} if it has none. */
    public String extractTokenId(String token) {
        return extractAllClaims(token).getId();
    }

    public Instant extractIssuedAt(String token) {
        Date issuedAt = extractAllClaims(token).getIssuedAt();
        return issuedAt == null ? null : issuedAt.toInstant();
    }

    public Instant extractExpiration(String token) {
        return extractAllClaims(token).getExpiration().toInstant();
    }

    public boolean isTokenValid(String token, UserDetails userDetails) {
        final String username = extractUsername(token);
        return username.equals(userDetails.getUsername()) && !isTokenExpired(token);
    }

    public boolean isRefreshToken(String token) {
        try {
            Claims claims = extractAllClaims(token);
            return "refresh".equals(claims.get("tokenType", String.class));
        } catch (Exception e) {
            return false;
        }
    }

    public boolean isServiceToken(String token) {
        try {
            Claims claims = extractAllClaims(token);
            return Boolean.TRUE.equals(claims.get("service", Boolean.class));
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * True only for a service token whose {@code aud} names {@code audience}: a token minted for one
     * service can't be replayed against another.
     */
    public boolean isServiceTokenFor(String token, String audience) {
        try {
            Claims claims = extractAllClaims(token);
            return Boolean.TRUE.equals(claims.get("service", Boolean.class))
                    && claims.getAudience() != null
                    && claims.getAudience().contains(audience);
        } catch (Exception e) {
            return false;
        }
    }

    private boolean isTokenExpired(String token) {
        return extractAllClaims(token).getExpiration().before(new Date());
    }

    private Claims extractAllClaims(String token) {
        return Jwts.parser()
                .verifyWith(secretKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public long getExpirationMs() {
        return expirationMs;
    }

    public long getRefreshExpirationMs() {
        return refreshExpirationMs;
    }

    private static String newTokenId() {
        return UUID.randomUUID().toString();
    }

    public long getServiceTokenExpirationMs() {
        return serviceTokenExpirationMs;
    }

    /**
     * Short-lived token for calling {@code serviceName}: subject and audience are the target service,
     * and it expires after {@code app.jwt.service-token-expiration} (60 s by default).
     */
    public String generateServiceToken(String serviceName) {
        return Jwts.builder()
                .id(newTokenId())
                .subject(serviceName)
                .audience().add(serviceName).and()
                .claim("service", true)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + serviceTokenExpirationMs))
                .signWith(secretKey, Jwts.SIG.HS256)
                .compact();
    }
}