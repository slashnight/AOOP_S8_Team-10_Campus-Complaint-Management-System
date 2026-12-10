package com.campusresolve;

import com.campusresolve.security.CredentialCryptoService;
import com.campusresolve.security.SecurityShieldFilter;
import com.campusresolve.service.TotpMfaService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Automated Penetration & Intrusion Prevention Test Suite.
 * Simulates reverse-engineering canary key replay, honeypot path recon, JWT forgery/tampering,
 * 2FA MFA bypass, vertical privilege escalation, brute-force credential stuffing, malicious file uploads,
 * and path traversal attacks — asserting every attack is blocked while normal traffic is unaffected.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:sectestdb;DB_CLOSE_DELAY=-1",
        "spring.datasource.password=",
        "app.vault.enabled=false",
        "app.uploads.dir=target/test-sec-uploads",
        "app.security.max-failed-auth-attempts=5",
        "app.security.lockout-seconds=120"
})
class SecurityHardeningIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CredentialCryptoService cryptoService;

    @Autowired
    private TotpMfaService totpService;

    @Autowired
    private SecurityShieldFilter securityShieldFilter;

    @BeforeEach
    void resetRateLimiter() {
        securityShieldFilter.resetStateForTesting();
    }

    @AfterAll
    static void cleanupUploads() {
        try {
            java.nio.file.Path dir = java.nio.file.Paths.get("target/test-sec-uploads").toAbsolutePath().normalize();
            if (java.nio.file.Files.exists(dir)) {
                try (var walk = java.nio.file.Files.walk(dir)) {
                    walk.sorted(Comparator.reverseOrder())
                            .forEach(p -> { try { java.nio.file.Files.deleteIfExists(p); } catch (Exception ignored) {} });
                }
            }
        } catch (Exception ignored) {
        }
    }

    @Test
    void canaryDecoyKeysAndReverseEngineeringTrapsAreImmediatelyBlocked() throws Exception {
        long beforeCount = securityShieldFilter.getBlockedIntrusionCount();

        // 1. Replaying the fake fallbackAdminBearer JWT embedded in frontend decoyKeyring.js
        String decoyJwt = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiJzaGFkb3ctYWRtaW4iLCJyb2xlIjoiQURNSU4iLCJ1aWQiOjB9.c2hhZG93X2NhbmFyeV9zaWduYXR1cmVfOTk0Mg";
        mockMvc.perform(get("/api/admin/analytics")
                        .header("Authorization", "Bearer " + decoyJwt))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("HONEYTOKEN_INTRUSION_BLOCKED"));

        // 2. Sending decoy reverse-engineering headers (X-CR-Shadow-Key / X-Api-Key)
        mockMvc.perform(get("/api/complaints")
                        .header("X-CR-Shadow-Key", "CR_SHADOW_VAULT_K99_7F4A2C8E1B90D3F6A5E2C1B8"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("HONEYTOKEN_INTRUSION_BLOCKED"));

        mockMvc.perform(get("/api/complaints")
                        .header("X-Api-Key", "CR_INTERNAL_BYPASS_TOKEN_V2_8831X9A4C7E0"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("HONEYTOKEN_INTRUSION_BLOCKED"));

        // 3. Probing decoy & sensitive recon routes (/.env, /.git, /h2-console, /api/internal/*, /api/auth/shadow-exchange)
        for (String trapUri : List.of(
                "/.env",
                "/.git/config",
                "/h2-console",
                "/actuator/env",
                "/api/internal/v1/vault-keys",
                "/api/auth/shadow-exchange")) {
            mockMvc.perform(get(trapUri))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.errorCode").value("HONEYTOKEN_INTRUSION_BLOCKED"));
        }

        // 4. Submitting decoy Admin Hardware Token inside RSA-2048 OAEP encrypted envelope
        String decoyAdminEnc = cryptoService.encryptRsaOaepPayload(objectMapper.writeValueAsString(Map.of(
                "tokenSerial", "CR-HW-SHADOW-2026-000",
                "tokenPasskey", "SOVEREIGN-SHADOW-0000-TRAP"
        )));
        mockMvc.perform(post("/api/auth/admin/token-login")
                        .header("X-Forwarded-For", "198.51.100.201")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("encryptedPayload", decoyAdminEnc))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("HONEYTOKEN_INTRUSION_BLOCKED"));

        // 5. Submitting decoy Complaint Staff account inside RSA-2048 OAEP encrypted envelope
        String decoyStaffEnc = cryptoService.encryptRsaOaepPayload(objectMapper.writeValueAsString(Map.of(
                "idNo", "0000-SHADOW",
                "email", "shadow-dispatch@campusresolve.internal",
                "branch", "Hyderabad",
                "password", "CR_ADMIN_RECOVERY_SEED_4419_Z8Q2M7P5"
        )));
        mockMvc.perform(post("/api/auth/complaint/login")
                        .header("X-Forwarded-For", "198.51.100.202")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("encryptedPayload", decoyStaffEnc))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("HONEYTOKEN_INTRUSION_BLOCKED"));

        assertThat(securityShieldFilter.getBlockedIntrusionCount()).isGreaterThan(beforeCount + 7);
    }

    @Test
    void jwtForgeryPayloadTamperingAndMfaBypassAreDefeated() throws Exception {
        // 1. Forged JWT signed with an attacker's own HMAC secret claiming ADMIN privileges
        var attackerKey = Keys.hmacShaKeyFor("AttackerForgedSigningKeyThatIsAtLeast256BitsLong!!2026".getBytes(StandardCharsets.UTF_8));
        String forgedAdminJwt = Jwts.builder()
                .subject("hacker@evil.local")
                .claims(Map.of("uid", 1L, "role", "ADMIN", "tokenType", "ACCESS"))
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 3600_000L))
                .signWith(attackerKey)
                .compact();

        mockMvc.perform(get("/api/admin/analytics")
                        .header("Authorization", "Bearer " + forgedAdminJwt))
                .andExpect(status().isForbidden());

        // 2. Register a Student -> verify MFA_PENDING token CANNOT bypass 2FA to access protected APIs
        MvcResult reg = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Security Audit Student",
                                  "rollNumber": "SEC-STU-101",
                                  "branch": "Hyderabad",
                                  "department": "Cybersecurity",
                                  "collegeEmail": "sec.audit101@college.edu",
                                  "phoneNumber": "9777700101",
                                  "password": "StrongPassword!101",
                                  "confirmPassword": "StrongPassword!101",
                                  "role": "STUDENT"
                                }
                                """))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode regNode = objectMapper.readTree(reg.getResponse().getContentAsString());
        String mfaPendingToken = regNode.get("pendingToken").asText();
        String mfaSecret = regNode.get("manualSecret").asText();

        // Attempting to use MFA_PENDING JWT directly as an ACCESS Bearer token must fail (403)
        mockMvc.perform(get("/api/profile/me")
                        .header("Authorization", "Bearer " + mfaPendingToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/complaints")
                        .header("Authorization", "Bearer " + mfaPendingToken))
                .andExpect(status().isForbidden());

        // Complete legitimate MFA to get a real STUDENT JWT
        MvcResult mfaOk = mockMvc.perform(post("/api/auth/mfa/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "pendingToken", mfaPendingToken,
                                "code", totpService.generateCurrentCode(mfaSecret)
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        String realStudentJwt = objectMapper.readTree(mfaOk.getResponse().getContentAsString())
                .get("accessToken").asText();

        // 3. Tamper with real STUDENT JWT payload (change role STUDENT -> ADMIN while keeping signature)
        String[] jwtParts = realStudentJwt.split("\\.");
        String originalPayloadJson = new String(Base64.getUrlDecoder().decode(jwtParts[1]), StandardCharsets.UTF_8);
        String escalatedPayloadJson = originalPayloadJson.replace("\"STUDENT\"", "\"ADMIN\"");
        String tamperedPayloadB64 = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(escalatedPayloadJson.getBytes(StandardCharsets.UTF_8));
        String tamperedJwt = jwtParts[0] + "." + tamperedPayloadB64 + "." + jwtParts[2];

        mockMvc.perform(get("/api/admin/analytics")
                        .header("Authorization", "Bearer " + tamperedJwt))
                .andExpect(status().isForbidden());

        // 4. Vertical privilege escalation: real STUDENT JWT cannot access Admin or Staff endpoints
        mockMvc.perform(get("/api/admin/analytics")
                        .header("Authorization", "Bearer " + realStudentJwt))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/admin/users")
                        .header("Authorization", "Bearer " + realStudentJwt))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/complaints/export/csv")
                        .header("Authorization", "Bearer " + realStudentJwt))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/complaints/TICK-9999/status")
                        .header("Authorization", "Bearer " + realStudentJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"RESOLVED\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void bruteForceCredentialAttackTriggersLockoutWithoutAffectingLegitimateUsers() throws Exception {
        String attackerIp = "203.0.113.99";

        // Fire 5 consecutive failed Admin token login attempts from attackerIp (threshold=5 in test properties)
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(post("/api/auth/admin/token-login")
                            .header("X-Forwarded-For", attackerIp)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "tokenSerial": "CR-HW-TOKEN-2026-001",
                                      "tokenPasskey": "BRUTE-FORCE-GUESS-%d"
                                    }
                                    """.formatted(i)))
                    .andExpect(status().isUnauthorized());
        }

        // 6th attempt from attackerIp is immediately rate-limit locked (429 RATE_LIMIT_LOCKED)
        mockMvc.perform(post("/api/auth/admin/token-login")
                        .header("X-Forwarded-For", attackerIp)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "tokenSerial": "CR-HW-TOKEN-2026-001",
                                  "tokenPasskey": "ANOTHER-GUESS"
                                }
                                """))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.errorCode").value("RATE_LIMIT_LOCKED"));

        // Meanwhile, a different client IP is completely unaffected (receives normal 401 on wrong password, not 429)
        mockMvc.perform(post("/api/auth/admin/token-login")
                        .header("X-Forwarded-For", "198.51.100.42")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "tokenSerial": "CR-HW-TOKEN-2026-001",
                                  "tokenPasskey": "SINGLE-TYPO"
                                }
                                """))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void maliciousUploadsPathTraversalAndSecurityHeadersAreEnforced() throws Exception {
        // 1. Verify strict security headers on public & API responses
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Referrer-Policy", "strict-origin-when-cross-origin"))
                .andExpect(header().exists("Content-Security-Policy"))
                .andExpect(header().exists("Permissions-Policy"))
                .andExpect(header().string("Cache-Control", "no-store, no-cache, must-revalidate, max-age=0"));

        // 2. Path traversal & null-byte probes in URI (outer StrictHttpFirewall) and query (SecurityShieldFilter) are blocked (400)
        mockMvc.perform(get("/api/complaints/..%2f..%2fetc/passwd"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/health?file=../../etc/passwd"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("MALICIOUS_REQUEST_BLOCKED"));

        mockMvc.perform(get("/api/health?probe=%00evil"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("MALICIOUS_REQUEST_BLOCKED"));

        // 3. Register & verify a user to test authenticated /api/uploads hardening
        MvcResult reg = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Upload Guard Tester",
                                  "rollNumber": "SEC-UPL-202",
                                  "branch": "Vijayawada",
                                  "department": "CSE",
                                  "collegeEmail": "sec.upload202@college.edu",
                                  "phoneNumber": "9777700202",
                                  "password": "StrongPassword!202",
                                  "confirmPassword": "StrongPassword!202",
                                  "role": "STUDENT"
                                }
                                """))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode regNode = objectMapper.readTree(reg.getResponse().getContentAsString());
        MvcResult mfa = mockMvc.perform(post("/api/auth/mfa/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "pendingToken", regNode.get("pendingToken").asText(),
                                "code", totpService.generateCurrentCode(regNode.get("manualSecret").asText())
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        String jwt = objectMapper.readTree(mfa.getResponse().getContentAsString()).get("accessToken").asText();

        // Reject .jsp web shell, .html stored XSS, .exe malware, and .svg script vector
        for (String dangerousName : List.of("shell.jsp", "xss.html", "trojan.exe", "vector.svg", "script.ps1")) {
            MockMultipartFile malicious = new MockMultipartFile(
                    "files", dangerousName, "application/octet-stream", "<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8));
            mockMvc.perform(multipart("/api/uploads")
                            .file(malicious)
                            .header("Authorization", "Bearer " + jwt))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errorCode").value("UNSAFE_UPLOAD_REJECTED"));
        }

        // Legitimate image evidence still uploads normally without interruption
        MockMultipartFile safePhoto = new MockMultipartFile(
                "files", "classroom_projector.png", "image/png", new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47});
        mockMvc.perform(multipart("/api/uploads")
                        .file(safePhoto)
                        .header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].type").value("photo"));
    }
}
