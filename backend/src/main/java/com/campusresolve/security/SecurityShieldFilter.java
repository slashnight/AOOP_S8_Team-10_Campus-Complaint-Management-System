package com.campusresolve.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Collections;
import java.util.Enumeration;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Active Web & API Intrusion Prevention Filter:
 * 1. Injects browser hardening headers (CSP frame-ancestors/object-src, nosniff, Referrer-Policy, Permissions-Policy).
 * 2. Blocks path traversal, null-byte injection, and recon/honeypot path probes (/.env, /.git, /h2-console, /api/internal/*).
 * 3. Detects and blocks reverse-engineered Canary / Honeytoken decoy keys & headers (403 HONEYTOKEN_INTRUSION_BLOCKED).
 * 4. Enforces sliding-window brute-force rate limiting on authentication endpoints (429 RATE_LIMIT_LOCKED).
 */
@Component
public class SecurityShieldFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(SecurityShieldFilter.class);

    private static final Set<String> AUTH_LOGIN_PATHS = Set.of(
            "/api/auth/login",
            "/api/auth/mfa/verify",
            "/api/auth/complaint/login",
            "/api/auth/admin/token-login"
    );

    private record FailureWindow(int count, long windowStartEpochSec, long lockedUntilEpochSec) {}

    private final ConcurrentHashMap<String, FailureWindow> authFailures = new ConcurrentHashMap<>();
    private final AtomicLong blockedIntrusionCount = new AtomicLong(0);
    private final int maxFailedAttempts;
    private final long lockoutSeconds;

    public SecurityShieldFilter(
            @Value("${app.security.max-failed-auth-attempts:8}") int maxFailedAttempts,
            @Value("${app.security.lockout-seconds:300}") long lockoutSeconds) {
        this.maxFailedAttempts = Math.max(3, maxFailedAttempts);
        this.lockoutSeconds = Math.max(10L, lockoutSeconds);
    }

    public long getBlockedIntrusionCount() {
        return blockedIntrusionCount.get();
    }

    public void resetStateForTesting() {
        authFailures.clear();
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        applyHardeningHeaders(request, response);

        String rawUri = request.getRequestURI() != null ? request.getRequestURI() : "";
        String rawQuery = request.getQueryString() != null ? request.getQueryString() : "";

        // 1. Block path traversal & null-byte injection
        if (isMaliciousRequest(request, rawUri, rawQuery)) {
            blockIntrusion(request, response, 400, "MALICIOUS_REQUEST_BLOCKED",
                    "Malformed or unsafe request URI rejected by security shield.");
            return;
        }

        // 2. Block honeypot / sensitive recon paths (/.env, /.git, /h2-console, /api/internal/*)
        if (CanaryDecoyRegistry.isTrapPath(rawUri)) {
            blockIntrusion(request, response, 403, "HONEYTOKEN_INTRUSION_BLOCKED",
                    "Intrusion attempt detected and blocked by CampusResolve Security Shield.");
            return;
        }

        // 3. Block any request presenting reverse-engineered Canary decoy headers or fake Bearer/API tokens
        if (hasCanaryTrapHeaderOrToken(request)) {
            blockIntrusion(request, response, 403, "HONEYTOKEN_INTRUSION_BLOCKED",
                    "Decoy canary key detected. Unauthorized reverse-engineering attempt blocked.");
            return;
        }

        // 4. Sliding-window brute-force lockout on authentication endpoints
        boolean isProtectedAuthEndpoint = "POST".equalsIgnoreCase(request.getMethod())
                && AUTH_LOGIN_PATHS.contains(rawUri);
        String clientIp = resolveClientIp(request);

        if (isProtectedAuthEndpoint) {
            long nowSec = Instant.now().getEpochSecond();
            FailureWindow win = authFailures.get(clientIp);
            if (win != null && win.lockedUntilEpochSec() > nowSec) {
                long remaining = win.lockedUntilEpochSec() - nowSec;
                writeErrorJson(response, 429, "RATE_LIMIT_LOCKED",
                        "Too many failed authentication attempts. Access temporarily locked for " + remaining + "s.",
                        rawUri);
                return;
            }
        }

        filterChain.doFilter(request, response);

        if (isProtectedAuthEndpoint) {
            int status = response.getStatus();
            if (status == HttpServletResponse.SC_UNAUTHORIZED || status == HttpServletResponse.SC_FORBIDDEN) {
                recordAuthFailure(clientIp);
            } else if (status >= 200 && status < 300) {
                authFailures.remove(clientIp);
            }
        }
    }

    private void applyHardeningHeaders(HttpServletRequest request, HttpServletResponse response) {
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Referrer-Policy", "strict-origin-when-cross-origin");
        response.setHeader("Permissions-Policy", "geolocation=(), microphone=(), camera=()");
        response.setHeader("Content-Security-Policy", "frame-ancestors 'self'; object-src 'none'; base-uri 'self'");
        if (request.getRequestURI() != null && request.getRequestURI().startsWith("/api/")) {
            response.setHeader("Cache-Control", "no-store, no-cache, must-revalidate, max-age=0");
            response.setHeader("Pragma", "no-cache");
        }
    }

    private boolean isMaliciousRequest(HttpServletRequest request, String rawUri, String rawQuery) {
        String lowerUri = rawUri.toLowerCase(Locale.ROOT);
        if (lowerUri.contains("..") || lowerUri.contains("%2e%2e") || lowerUri.contains("%00") || lowerUri.contains("\0")) {
            return true;
        }
        try {
            String decodedOnce = URLDecoder.decode(rawUri, StandardCharsets.UTF_8);
            String decodedTwice = URLDecoder.decode(decodedOnce, StandardCharsets.UTF_8);
            if (decodedTwice.contains("..") || decodedTwice.contains("\0") || decodedTwice.contains("\\")) {
                return true;
            }
        } catch (IllegalArgumentException e) {
            return true;
        }

        if (!rawQuery.isEmpty() && containsTraversalOrNullByte(rawQuery)) {
            return true;
        }

        var paramMap = request.getParameterMap();
        if (paramMap != null) {
            for (String[] values : paramMap.values()) {
                if (values == null) continue;
                for (String val : values) {
                    if (val != null && containsTraversalOrNullByte(val)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private boolean containsTraversalOrNullByte(String input) {
        String lower = input.toLowerCase(Locale.ROOT);
        if (lower.contains("../") || lower.contains("..\\")
                || lower.contains("%2e%2e/") || lower.contains("%2e%2e%2f")
                || lower.contains("%00") || lower.contains("%2500") || lower.contains("\0")) {
            return true;
        }
        try {
            String decoded = URLDecoder.decode(input, StandardCharsets.UTF_8).toLowerCase(Locale.ROOT);
            return decoded.contains("../") || decoded.contains("..\\") || decoded.contains("%00") || decoded.contains("\0");
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private boolean hasCanaryTrapHeaderOrToken(HttpServletRequest request) {
        Enumeration<String> headerNames = request.getHeaderNames();
        if (headerNames == null) return false;

        for (String name : Collections.list(headerNames)) {
            String lowerName = name.toLowerCase(Locale.ROOT);
            if (CanaryDecoyRegistry.TRAP_HEADERS.contains(lowerName)) {
                return true;
            }
            if ("authorization".equals(lowerName) || "x-api-key".equals(lowerName) || lowerName.startsWith("x-cr-")) {
                String val = request.getHeader(name);
                if (CanaryDecoyRegistry.containsDecoySecret(val)) {
                    return true;
                }
            }
        }
        return false;
    }

    private void recordAuthFailure(String clientIp) {
        long nowSec = Instant.now().getEpochSecond();
        authFailures.compute(clientIp, (k, existing) -> {
            if (existing == null || (nowSec - existing.windowStartEpochSec()) > lockoutSeconds) {
                return new FailureWindow(1, nowSec, 0L);
            }
            int nextCount = existing.count() + 1;
            long lockUntil = nextCount >= maxFailedAttempts ? (nowSec + lockoutSeconds) : 0L;
            return new FailureWindow(nextCount, existing.windowStartEpochSec(), lockUntil);
        });
    }

    private String resolveClientIp(HttpServletRequest request) {
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            return xff.split(",")[0].trim();
        }
        return request.getRemoteAddr() != null ? request.getRemoteAddr() : "unknown";
    }

    private void blockIntrusion(
            HttpServletRequest request,
            HttpServletResponse response,
            int status,
            String errorCode,
            String message) throws IOException {
        long total = blockedIntrusionCount.incrementAndGet();
        log.warn("[SECURITY-CANARY-ALERT #{}] Blocked {} {} from IP={} -> {}",
                total, request.getMethod(), request.getRequestURI(), resolveClientIp(request), errorCode);
        writeErrorJson(response, status, errorCode, message, request.getRequestURI());
    }

    private void writeErrorJson(
            HttpServletResponse response,
            int status,
            String errorCode,
            String message,
            String path) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        String safePath = path != null ? path.replace("\"", "") : "";
        String json = String.format(
                "{\"timestamp\":\"%s\",\"status\":%d,\"errorCode\":\"%s\",\"message\":\"%s\",\"error\":\"%s\",\"path\":\"%s\"}",
                Instant.now().toString(), status, errorCode, message, message, safePath
        );
        response.getWriter().write(org.owasp.encoder.Encode.forHtml(json));
    }
}
