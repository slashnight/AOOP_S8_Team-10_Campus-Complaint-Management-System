package com.campusresolve.security;

import com.fasterxml.jackson.databind.ObjectMapper;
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
import org.springframework.web.util.HtmlUtils;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Collections;
import java.util.Enumeration;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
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
    private static final ObjectMapper ERROR_MAPPER = new ObjectMapper();

    private static final Set<String> AUTH_LOGIN_PATHS = Set.of(
            "/api/auth/login",
            "/api/auth/mfa/verify",
            "/api/auth/complaint/login",
            "/api/auth/admin/token-login"
    );

    private static final Set<String> AUTH_RATE_LIMITED_PATHS = Set.of(
            "/api/auth/register",
            "/api/auth/login",
            "/api/auth/mfa/verify",
            "/api/auth/complaint/login",
            "/api/auth/admin/token-login"
    );

    private record FailureWindow(int count, long windowStartEpochSec, long lockedUntilEpochSec) {}
    private record RequestWindow(int count, long windowStartEpochSec) {}

    private static final int MAX_TRACKED_IPS = 10_000;
    private static final long REQUEST_WINDOW_SECONDS = 60L;
    private final ConcurrentHashMap<String, FailureWindow> authFailures = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, RequestWindow> authRequestWindows = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, AtomicInteger> inFlightAuthRequests = new ConcurrentHashMap<>();
    private final AtomicLong blockedIntrusionCount = new AtomicLong(0);
    private final int maxFailedAttempts;
    private final int maxAdminFailedAttempts;
    private final long lockoutSeconds;
    private final int authRequestsPerMinute;
    private final int registerRequestsPerMinute;
    private final int maxConcurrentAuthPerIp;
    private final boolean trustProxyHeaders;
    private final Set<String> adminAllowedIps;

    public SecurityShieldFilter(
            @Value("${app.security.max-failed-auth-attempts:8}") int maxFailedAttempts,
            @Value("${app.security.max-admin-failed-attempts:5}") int maxAdminFailedAttempts,
            @Value("${app.security.lockout-seconds:300}") long lockoutSeconds,
            @Value("${app.security.auth-requests-per-minute:25}") int authRequestsPerMinute,
            @Value("${app.security.register-requests-per-minute:10}") int registerRequestsPerMinute,
            @Value("${app.security.max-concurrent-auth-per-ip:4}") int maxConcurrentAuthPerIp,
            @Value("${app.security.trust-proxy-headers:false}") boolean trustProxyHeaders,
            @Value("${app.security.admin-allowed-ips:}") String adminAllowedIpsCsv) {
        this.maxFailedAttempts = Math.max(3, maxFailedAttempts);
        this.maxAdminFailedAttempts = Math.max(3, maxAdminFailedAttempts);
        this.lockoutSeconds = Math.max(10L, lockoutSeconds);
        this.authRequestsPerMinute = Math.max(5, authRequestsPerMinute);
        this.registerRequestsPerMinute = Math.max(3, registerRequestsPerMinute);
        this.maxConcurrentAuthPerIp = Math.max(1, maxConcurrentAuthPerIp);
        this.trustProxyHeaders = trustProxyHeaders;
        this.adminAllowedIps = parseIpList(adminAllowedIpsCsv);
    }

    public int getAuthRequestsPerMinute() {
        return authRequestsPerMinute;
    }

    public int getRegisterRequestsPerMinute() {
        return registerRequestsPerMinute;
    }

    public int getMaxConcurrentAuthPerIp() {
        return maxConcurrentAuthPerIp;
    }

    private Set<String> parseIpList(String csv) {
        if (csv == null || csv.isBlank()) {
            return Set.of();
        }
        Set<String> set = new java.util.HashSet<>();
        for (String item : csv.split(",")) {
            String trimmed = item.trim();
            if (!trimmed.isEmpty()) set.add(trimmed);
        }
        return Set.copyOf(set);
    }

    public long getBlockedIntrusionCount() {
        return blockedIntrusionCount.get();
    }

    public void resetStateForTesting() {
        authFailures.clear();
        authRequestWindows.clear();
        inFlightAuthRequests.clear();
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

        // 4. Optional Admin IP Allowlist (enabled when ADMIN_ALLOWED_IPS is configured in production)
        boolean isAdminEndpoint = rawUri.startsWith("/api/admin") || rawUri.equals("/api/auth/admin/token-login");
        String clientIp = resolveClientIp(request);
        if (isAdminEndpoint && !adminAllowedIps.isEmpty() && !adminAllowedIps.contains(clientIp)) {
            blockIntrusion(request, response, 403, "ADMIN_IP_RESTRICTED",
                    "Admin portal access denied from unauthorized IP address.");
            return;
        }
        if (isAdminEndpoint) {
            response.setHeader("X-Frame-Options", "DENY");
        }

        // 5. Per-IP Request Burst, Registration Spam & Concurrency Rate Limiting on auth POST endpoints
        boolean isPost = "POST".equalsIgnoreCase(request.getMethod());
        boolean isAdminLogin = isPost && "/api/auth/admin/token-login".equals(rawUri);
        boolean isRegister = isPost && "/api/auth/register".equals(rawUri);
        boolean isProtectedAuthEndpoint = isPost && AUTH_LOGIN_PATHS.contains(rawUri);
        boolean isRateLimitedAuth = isPost && AUTH_RATE_LIMITED_PATHS.contains(rawUri);
        String bucketKey = isAdminLogin ? ("ADMIN:" + clientIp) : clientIp;

        if (isProtectedAuthEndpoint) {
            long nowSec = Instant.now().getEpochSecond();
            FailureWindow win = authFailures.get(bucketKey);
            if (win != null && win.lockedUntilEpochSec() > nowSec) {
                long remaining = win.lockedUntilEpochSec() - nowSec;
                response.setHeader("Retry-After", String.valueOf(remaining));
                writeErrorJson(response, 429, "RATE_LIMIT_LOCKED",
                        "Too many failed authentication attempts. Access temporarily locked for " + remaining + "s.",
                        rawUri);
                return;
            }
        }

        if (isRateLimitedAuth) {
            String rateBucket = (isRegister ? "REG:" : (isAdminLogin ? "ADMLOGIN:" : "AUTH:")) + clientIp;
            int rpmLimit = isRegister ? registerRequestsPerMinute : authRequestsPerMinute;
            long retryAfter = checkAndIncrementRequestWindow(rateBucket, rpmLimit);
            if (retryAfter > 0L) {
                blockedIntrusionCount.incrementAndGet();
                response.setHeader("Retry-After", String.valueOf(retryAfter));
                writeErrorJson(response, 429, "RATE_LIMIT_EXCEEDED",
                        "Too many requests from this address. Please wait " + retryAfter + "s before trying again.",
                        rawUri);
                return;
            }

            // Concurrency guard prevents simultaneous parallel login/register flooding from one IP
            String flightKey = clientIp + ":" + rawUri;
            AtomicInteger inFlight = inFlightAuthRequests.computeIfAbsent(flightKey, k -> new AtomicInteger(0));
            if (inFlight.incrementAndGet() > maxConcurrentAuthPerIp) {
                inFlight.decrementAndGet();
                blockedIntrusionCount.incrementAndGet();
                response.setHeader("Retry-After", "2");
                writeErrorJson(response, 429, "RATE_LIMIT_CONCURRENT",
                        "Too many simultaneous requests. Please wait a moment before submitting again.",
                        rawUri);
                return;
            }
            try {
                filterChain.doFilter(request, response);
            } finally {
                if (inFlight.decrementAndGet() <= 0) {
                    inFlightAuthRequests.remove(flightKey, inFlight);
                }
            }
        } else {
            filterChain.doFilter(request, response);
        }

        if (isProtectedAuthEndpoint) {
            int status = response.getStatus();
            if (status == HttpServletResponse.SC_UNAUTHORIZED || status == HttpServletResponse.SC_FORBIDDEN) {
                int threshold = isAdminLogin ? Math.min(maxAdminFailedAttempts, maxFailedAttempts) : maxFailedAttempts;
                recordAuthFailure(bucketKey, threshold);
            } else if (status >= 200 && status < 300) {
                authFailures.remove(bucketKey);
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
        if (request.isSecure() || (trustProxyHeaders && "https".equalsIgnoreCase(request.getHeader("X-Forwarded-Proto")))) {
            response.setHeader("Strict-Transport-Security", "max-age=31536000; includeSubDomains");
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

    private long checkAndIncrementRequestWindow(String rateBucket, int maxPerMinute) {
        long nowSec = Instant.now().getEpochSecond();
        if (authRequestWindows.size() >= MAX_TRACKED_IPS) {
            authRequestWindows.entrySet().removeIf(e -> (nowSec - e.getValue().windowStartEpochSec()) >= REQUEST_WINDOW_SECONDS);
            if (authRequestWindows.size() >= MAX_TRACKED_IPS) {
                authRequestWindows.clear();
            }
        }
        final long[] retryAfter = {0L};
        authRequestWindows.compute(rateBucket, (k, existing) -> {
            if (existing == null || (nowSec - existing.windowStartEpochSec()) >= REQUEST_WINDOW_SECONDS) {
                return new RequestWindow(1, nowSec);
            }
            if (existing.count() >= maxPerMinute) {
                long elapsed = nowSec - existing.windowStartEpochSec();
                retryAfter[0] = Math.max(1L, REQUEST_WINDOW_SECONDS - elapsed);
                return existing;
            }
            return new RequestWindow(existing.count() + 1, existing.windowStartEpochSec());
        });
        return retryAfter[0];
    }

    private void recordAuthFailure(String bucketKey, int threshold) {
        long nowSec = Instant.now().getEpochSecond();
        if (authFailures.size() >= MAX_TRACKED_IPS) {
            authFailures.entrySet().removeIf(entry -> {
                FailureWindow fw = entry.getValue();
                return fw.lockedUntilEpochSec() <= nowSec && (nowSec - fw.windowStartEpochSec()) > lockoutSeconds;
            });
            if (authFailures.size() >= MAX_TRACKED_IPS) {
                authFailures.clear();
            }
        }
        authFailures.compute(bucketKey, (k, existing) -> {
            if (existing == null || (nowSec - existing.windowStartEpochSec()) > lockoutSeconds) {
                return new FailureWindow(1, nowSec, 0L);
            }
            int nextCount = existing.count() + 1;
            long lockUntil = nextCount >= threshold ? (nowSec + lockoutSeconds) : 0L;
            return new FailureWindow(nextCount, existing.windowStartEpochSec(), lockUntil);
        });
    }

    private String resolveClientIp(HttpServletRequest request) {
        if (trustProxyHeaders) {
            String xff = request.getHeader("X-Forwarded-For");
            if (xff != null && !xff.isBlank()) {
                return xff.split(",")[0].trim();
            }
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
        String safeMethod = sanitizeLog(request.getMethod());
        String safeUri = sanitizeLog(request.getRequestURI());
        String safeIp = sanitizeLog(resolveClientIp(request));
        log.warn("[SECURITY-CANARY-ALERT #{}] Blocked {} {} from IP={} -> {}",
                total, safeMethod, safeUri, safeIp, sanitizeLog(errorCode));
        writeErrorJson(response, status, errorCode, message, safeUri);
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
        java.util.Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("timestamp", Instant.now().toString());
        body.put("status", status);
        body.put("errorCode", errorCode != null ? errorCode : "ERROR");
        body.put("message", message != null ? message : "Request blocked.");
        body.put("error", message != null ? message : "Request blocked.");
        body.put("path", HtmlUtils.htmlEscape(path != null ? path : ""));
        ERROR_MAPPER.writeValue(response.getWriter(), body);
    }

    private String sanitizeLog(String raw) {
        if (raw == null) return "";
        return raw.replaceAll("[\\r\\n\\t]", "_");
    }
}
