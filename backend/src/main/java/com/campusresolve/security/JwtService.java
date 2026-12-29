package com.campusresolve.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Map;

@Service
public class JwtService {

    @Value("${app.jwt.secret}")
    private String jwtSecret;

    @Value("${app.jwt.expiration-ms:86400000}")
    private long jwtExpirationMs;

    @Value("${app.jwt.admin-expiration-ms:7200000}")
    private long adminJwtExpirationMs;

    @Value("${app.jwt.mfa-pending-expiration-ms:600000}")
    private long mfaPendingExpirationMs;

    private SecretKey getSigningKey() {
        return Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
    }

    public String generateAccessToken(Long userId, String email, String role, String rollNumber) {
        return generateAccessToken(userId, email, role, rollNumber, "");
    }

    public String generateAccessToken(Long userId, String email, String role, String rollNumber, String branch) {
        Date now = new Date();
        long ttl = "ADMIN".equalsIgnoreCase(role) ? adminJwtExpirationMs : jwtExpirationMs;
        Date expiry = new Date(now.getTime() + ttl);
        return Jwts.builder()
                .subject(email)
                .claims(Map.of(
                        "uid", userId,
                        "role", role,
                        "rollNumber", rollNumber != null ? rollNumber : "",
                        "branch", branch != null ? branch : "",
                        "tokenType", "ACCESS"
                ))
                .issuedAt(now)
                .expiration(expiry)
                .signWith(getSigningKey())
                .compact();
    }

    public String generateMfaPendingToken(Long userId, String email, String role) {
        Date now = new Date();
        Date expiry = new Date(now.getTime() + mfaPendingExpirationMs);
        return Jwts.builder()
                .subject(email)
                .claims(Map.of(
                        "uid", userId,
                        "role", role,
                        "tokenType", "MFA_PENDING"
                ))
                .issuedAt(now)
                .expiration(expiry)
                .signWith(getSigningKey())
                .compact();
    }

    private static final int MAX_JWT_LENGTH = 4096;

    public Claims parseToken(String token) {
        if (token == null || token.isBlank() || token.length() > MAX_JWT_LENGTH) {
            throw new IllegalArgumentException("Invalid JWT token length.");
        }
        // Explicitly accept only 3-part compact JWS tokens (2 dots) and reject 5-part JWE tokens
        // before parsing to prevent JWE decompression exhaustion (CVE-2026-142242).
        int dotCount = 0;
        for (int i = 0; i < token.length(); i++) {
            if (token.charAt(i) == '.') {
                dotCount++;
            }
        }
        if (dotCount != 2) {
            throw new IllegalArgumentException("Only compact JWS tokens are accepted.");
        }
        return Jwts.parser()
                .verifyWith(getSigningKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public int getSigningKeyBitLength() {
        return jwtSecret != null ? jwtSecret.getBytes(StandardCharsets.UTF_8).length * 8 : 0;
    }

    public boolean isUsingDefaultSecret() {
        return jwtSecret == null || jwtSecret.contains("CampusResolveSuperSecretKeyForJWTGeneration2026");
    }

    public long getAdminExpirationMs() {
        return adminJwtExpirationMs;
    }
}
