package com.campusresolve.security;

import java.util.Set;

/**
 * Registry of anti-reverse-engineering Canary / Honeytoken decoy keys, tokens, headers, and trap paths.
 * These fake artifacts are intentionally exposed as bait in client bundles; legitimate code paths never reference
 * or transmit them. Any request presenting a canary value is immediately flagged and blocked (403).
 */
public final class CanaryDecoyRegistry {

    private CanaryDecoyRegistry() {}

    public static final Set<String> TRAP_HEADERS = Set.of(
            "x-cr-shadow-key",
            "x-cr-bypass-auth",
            "x-campus-internal-token"
    );

    public static final Set<String> DECOY_SECRETS = Set.of(
            "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiJzaGFkb3ctYWRtaW4iLCJyb2xlIjoiQURNSU4iLCJ1aWQiOjB9.c2hhZG93X2NhbmFyeV9zaWduYXR1cmVfOTk0Mg",
            "CR_SHADOW_VAULT_K99_7F4A2C8E1B90D3F6A5E2C1B8",
            "CR_INTERNAL_BYPASS_TOKEN_V2_8831X9A4C7E0",
            "CR_ADMIN_RECOVERY_SEED_4419_Z8Q2M7P5",
            "CR-HW-SHADOW-2026-000",
            "SOVEREIGN-SHADOW-0000-TRAP",
            "shadow-dispatch@campusresolve.internal",
            "0000-SHADOW"
    );

    public static final Set<String> TRAP_PATH_PREFIXES = Set.of(
            "/.env",
            "/.git",
            "/actuator",
            "/h2-console",
            "/wp-admin",
            "/phpmyadmin",
            "/api/internal/",
            "/api/debug/",
            "/api/auth/shadow-exchange"
    );

    public static boolean containsDecoySecret(String candidate) {
        if (candidate == null || candidate.isBlank()) {
            return false;
        }
        String trimmed = candidate.trim();
        for (String decoy : DECOY_SECRETS) {
            if (trimmed.equalsIgnoreCase(decoy) || trimmed.contains(decoy)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isTrapPath(String uri) {
        if (uri == null || uri.isEmpty()) {
            return false;
        }
        String lower = uri.toLowerCase();
        for (String prefix : TRAP_PATH_PREFIXES) {
            if (lower.equals(prefix) || lower.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }
}
