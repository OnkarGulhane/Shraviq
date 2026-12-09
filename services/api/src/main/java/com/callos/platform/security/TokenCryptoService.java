package com.callos.platform.security;

import com.callos.platform.config.AppProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * Handles password hashing (BCrypt), short-lived HS256 access JWTs, and opaque token hashing.
 */
@Service
public class TokenCryptoService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final SecretKey signingKey;
    private final long accessTokenTtlSeconds;
    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(10);

    public TokenCryptoService(AppProperties properties) {
        String secret = properties.auth().jwtSecret();
        byte[] keyBytes = secret.getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length < 32) {
            throw new IllegalStateException(
                    "app.auth.jwt-secret must be at least 32 bytes for HS256 signing.");
        }
        this.signingKey = Keys.hmacShaKeyFor(keyBytes);
        this.accessTokenTtlSeconds = properties.auth().accessTokenTtlSeconds();
    }

    public String hashPassword(String rawPassword) {
        return passwordEncoder.encode(rawPassword);
    }

    public boolean matchesPassword(String rawPassword, String encodedHash) {
        if (rawPassword == null || encodedHash == null || encodedHash.isBlank()) {
            return false;
        }
        return passwordEncoder.matches(rawPassword, encodedHash);
    }

    public boolean meetsPasswordPolicy(String rawPassword) {
        if (rawPassword == null || rawPassword.length() < 8 || rawPassword.length() > 128) {
            return false;
        }
        boolean hasUpper = false;
        boolean hasLower = false;
        boolean hasDigit = false;
        for (int i = 0; i < rawPassword.length(); i++) {
            char c = rawPassword.charAt(i);
            if (Character.isUpperCase(c)) {
                hasUpper = true;
            } else if (Character.isLowerCase(c)) {
                hasLower = true;
            } else if (Character.isDigit(c)) {
                hasDigit = true;
            }
        }
        return hasUpper && hasLower && hasDigit;
    }

    public String generateOpaqueToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public String sha256Hex(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }

    public String createAccessToken(
            UUID userId, String email, long tokenVersion, UUID activeOrganizationId, UUID familyId) {
        Instant now = Instant.now();
        Instant expiresAt = now.plusSeconds(accessTokenTtlSeconds);

        var builder = Jwts.builder()
                .id(UUID.randomUUID().toString())
                .subject(userId.toString())
                .claim("email", email)
                .claim("tv", tokenVersion)
                .claim("sid", familyId.toString())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt));

        if (activeOrganizationId != null) {
            builder.claim("orgId", activeOrganizationId.toString());
        }

        return builder.signWith(signingKey).compact();
    }

    public Optional<AccessTokenClaims> parseAccessToken(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(signingKey)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();

            UUID userId = UUID.fromString(claims.getSubject());
            String email = claims.get("email", String.class);
            Number tvNum = claims.get("tv", Number.class);
            String sidRaw = claims.get("sid", String.class);
            String orgRaw = claims.get("orgId", String.class);

            if (email == null || tvNum == null || sidRaw == null) {
                return Optional.empty();
            }

            UUID orgId = (orgRaw != null && !orgRaw.isBlank()) ? UUID.fromString(orgRaw) : null;
            return Optional.of(
                    new AccessTokenClaims(userId, email, tvNum.longValue(), orgId, UUID.fromString(sidRaw)));
        } catch (JwtException | IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    public record AccessTokenClaims(
            UUID userId, String email, long tokenVersion, UUID organizationId, UUID sessionFamilyId) {}
}
