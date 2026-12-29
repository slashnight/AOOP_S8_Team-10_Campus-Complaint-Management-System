package com.campusresolve;

import com.campusresolve.security.CredentialCryptoService;
import com.campusresolve.security.JwtService;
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
        "app.security.lockout-seconds=120",
        "app.security.trust-proxy-headers=true"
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

    @Autowired
    private JwtService jwtService;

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

        // Reject disguised executable/script payloads even when renamed to .png/.jpg
        MockMultipartFile disguisedScript = new MockMultipartFile(
                "files", "fake_photo.png", "image/png", "<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/uploads")
                        .file(disguisedScript)
                        .header("Authorization", "Bearer " + jwt))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("UNSAFE_UPLOAD_REJECTED"));

        MockMultipartFile disguisedPe = new MockMultipartFile(
                "files", "fake_video.mp4", "video/mp4", new byte[]{'M', 'Z', 0x00, 0x00});
        mockMvc.perform(multipart("/api/uploads")
                        .file(disguisedPe)
                        .header("Authorization", "Bearer " + jwt))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("UNSAFE_UPLOAD_REJECTED"));

        // Legitimate image evidence still uploads normally without interruption
        MockMultipartFile safePhoto = new MockMultipartFile(
                "files", "classroom_projector.png", "image/png", new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47});
        mockMvc.perform(multipart("/api/uploads")
                        .file(safePhoto)
                        .header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].type").value("photo"));
    }

    @Test
    void branchCsvIsolationFormulaSanitizationIdorAndReplayDefenseWork() throws Exception {
        // 1. Register a Student in Hyderabad who submits a ticket containing a CSV formula injection payload
        MvcResult reg = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Formula Audit Student",
                                  "rollNumber": "SEC-CSV-303",
                                  "branch": "Hyderabad",
                                  "department": "CSE",
                                  "collegeEmail": "sec.csv303@college.edu",
                                  "phoneNumber": "9777700303",
                                  "password": "StrongPassword!303",
                                  "confirmPassword": "StrongPassword!303",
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
        String studentJwt = objectMapper.readTree(mfa.getResponse().getContentAsString()).get("accessToken").asText();

        MvcResult created = mockMvc.perform(post("/api/complaints")
                        .header("Authorization", "Bearer " + studentJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "=cmd|'/C calc'!A0",
                                "location", "Block A, Room 101",
                                "campusZone", "NORTH",
                                "description", "Testing CSV formula injection neutralization"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        String hydTicketCode = objectMapper.readTree(created.getResponse().getContentAsString())
                .get("ticketCode").asText();

        String vijStaffJwt = jwtService.generateAccessToken(9992L, "staff-vij", "COMPLAINT_STAFF", "STAFF-ENCRYPTED", "Vijayawada");
        String hydStaffJwt = jwtService.generateAccessToken(9991L, "staff-hyd", "COMPLAINT_STAFF", "STAFF-ENCRYPTED", "Hyderabad");
        String noBranchStaffJwt = jwtService.generateAccessToken(9993L, "staff-none", "COMPLAINT_STAFF", "STAFF-ENCRYPTED", "");

        // 2. Cross-branch CSV export leak must be blocked: Vijayawada & branchless staff MUST NOT see Hyderabad ticket
        MvcResult vijCsv = mockMvc.perform(get("/api/complaints/export/csv")
                        .header("Authorization", "Bearer " + vijStaffJwt))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(vijCsv.getResponse().getContentAsString()).doesNotContain(hydTicketCode);

        MvcResult noBranchList = mockMvc.perform(get("/api/complaints?status=all")
                        .header("Authorization", "Bearer " + noBranchStaffJwt))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(noBranchList.getResponse().getContentAsString()).doesNotContain(hydTicketCode);

        // 3. Hyderabad staff sees the ticket in CSV with dangerous leading '=' neutralized to "'="
        MvcResult hydCsv = mockMvc.perform(get("/api/complaints/export/csv")
                        .header("Authorization", "Bearer " + hydStaffJwt))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(hydCsv.getResponse().getContentAsString())
                .contains(hydTicketCode)
                .contains("\"'=cmd|'/C calc'!A0\"");

        // 4. Cross-branch reassignment IDOR MUST be denied (403 ACCESS_DENIED)
        mockMvc.perform(post("/api/complaints/" + hydTicketCode + "/assign?strategy=workload")
                        .header("Authorization", "Bearer " + vijStaffJwt))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));

        // 5. Expired encrypted Admin hardware token envelope (replay attack) MUST be rejected (401)
        String expiredAdminEnc = cryptoService.encryptRsaOaepPayload(objectMapper.writeValueAsString(Map.of(
                "tokenSerial", "CR-HW-TOKEN-2026-001",
                "tokenPasskey", "ANY-PASSKEY",
                "ts", System.currentTimeMillis() - 1_200_000L
        )));
        mockMvc.perform(post("/api/auth/admin/token-login")
                        .header("X-Forwarded-For", "198.51.100.250")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("encryptedPayload", expiredAdminEnc))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Encrypted hardware token envelope expired. Please try again."));
    }

    @Test
    void cryptoSelfTestAdminSecurityStatusAndStrictUserDataIsolationHold() throws Exception {
        // 1. In-memory cryptographic self-test verifies AES-256-GCM + RSA-2048 OAEP + Hybrid HYB1 round-trips
        assertThat(cryptoService.verifyCryptographicSelfTest()).isTrue();
        assertThat(jwtService.getSigningKeyBitLength()).isGreaterThanOrEqualTo(256);

        // 2. Non-admin users CANNOT access /api/admin/security-status or see another user's tickets
        String studentA = jwtService.generateAccessToken(8801L, "studentA@college.edu", "STUDENT", "STU-A1", "Hyderabad");
        String studentB = jwtService.generateAccessToken(8802L, "studentB@college.edu", "STUDENT", "STU-B1", "Hyderabad");
        String adminJwt = jwtService.generateAccessToken(1L, "admin@campusresolve.edu", "ADMIN", "CR-HW-TOKEN-2026-001", "All");

        mockMvc.perform(get("/api/admin/security-status")
                        .header("Authorization", "Bearer " + studentA))
                .andExpect(status().isForbidden());

        // 3. Admin security-status returns cipher health & zero secret key values with X-Frame-Options: DENY
        MvcResult secStatus = mockMvc.perform(get("/api/admin/security-status")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(jsonPath("$.cryptoSelfTestPassed").value(true))
                .andExpect(jsonPath("$.jwtKeyStrengthOk").value(true))
                .andExpect(jsonPath("$.adminCreationLocked").value(true))
                .andExpect(jsonPath("$.canaryHoneytokensActive").value(true))
                .andReturn();
        String secJson = secStatus.getResponse().getContentAsString();
        assertThat(secJson)
                .doesNotContain("CampusResolveVaultMasterKey")
                .doesNotContain("CampusResolveSuperSecretKeyForJWTGeneration");

        // 4. Student A submits a private ticket -> Student B CANNOT see it or acknowledge it even in the same branch
        MvcResult created = mockMvc.perform(post("/api/complaints")
                        .header("Authorization", "Bearer " + studentA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Private Student A Complaint",
                                "location", "Hostel Room 209",
                                "campusZone", "NORTH",
                                "description", "Must never be visible to Student B"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        String privateCode = objectMapper.readTree(created.getResponse().getContentAsString())
                .get("ticketCode").asText();

        MvcResult studentBList = mockMvc.perform(get("/api/complaints?status=all")
                        .header("Authorization", "Bearer " + studentB))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(studentBList.getResponse().getContentAsString()).doesNotContain(privateCode);

        mockMvc.perform(post("/api/complaints/" + privateCode + "/acknowledge")
                        .header("Authorization", "Bearer " + studentB))
                .andExpect(status().isForbidden());

        // 5. Admin JWT expires faster than standard user JWT (<= 2 hours default)
        assertThat(jwtService.getAdminExpirationMs()).isLessThanOrEqualTo(7_200_000L);
    }

    @Test
    void registrationAndLoginSpamRateLimitingBlockFloodsWithRetryAfter() throws Exception {
        String spammerIp = "203.0.113.150";
        // Default register limit is 10/min per IP -> 11th rapid call MUST return 429 RATE_LIMIT_EXCEEDED with Retry-After
        for (int i = 0; i < 10; i++) {
            mockMvc.perform(post("/api/auth/register")
                            .header("X-Forwarded-For", spammerIp)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"role\":\"STUDENT\"}"))
                    .andExpect(status().isBadRequest());
        }
        mockMvc.perform(post("/api/auth/register")
                        .header("X-Forwarded-For", spammerIp)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"STUDENT\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.errorCode").value("RATE_LIMIT_EXCEEDED"));

        // Different IP is completely unaffected
        mockMvc.perform(post("/api/auth/register")
                        .header("X-Forwarded-For", "198.51.100.77")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"STUDENT\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void mfaSecretNotLeakedOnReturningLoginBranchLockedUploadsProtectedAndHstsActive() throws Exception {
        // 1. Register + enroll a returning Student
        MvcResult reg = mockMvc.perform(post("/api/auth/register")
                        .header("X-Forwarded-For", "198.51.100.120")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "MFA Guard Student",
                                  "rollNumber": "SEC-MFA-404",
                                  "branch": "Hyderabad",
                                  "department": "CSE",
                                  "collegeEmail": "sec.mfa404@college.edu",
                                  "phoneNumber": "9777700404",
                                  "password": "StrongPassword!404",
                                  "confirmPassword": "StrongPassword!404",
                                  "role": "STUDENT"
                                }
                                """))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode regNode = objectMapper.readTree(reg.getResponse().getContentAsString());
        String mfaSecret = regNode.get("manualSecret").asText();

        MvcResult mfa = mockMvc.perform(post("/api/auth/mfa/verify")
                        .header("X-Forwarded-For", "198.51.100.120")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "pendingToken", regNode.get("pendingToken").asText(),
                                "code", totpService.generateCurrentCode(mfaSecret)
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        String studentJwt = objectMapper.readTree(mfa.getResponse().getContentAsString()).get("accessToken").asText();
        jakarta.servlet.http.Cookie mediaCookie = mfa.getResponse().getCookie("CR_MEDIA_AUTH");
        assertThat(mediaCookie).isNotNull();
        assertThat(mediaCookie.isHttpOnly()).isTrue();
        assertThat(mediaCookie.getSecure()).isTrue();

        // 2. Returning login MUST NOT leak manualSecret, qrCodeDataUrl, or otpauthUri before 2FA passes!
        MvcResult returningLogin = mockMvc.perform(post("/api/auth/login")
                        .header("X-Forwarded-For", "198.51.100.120")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "identifier": "sec.mfa404@college.edu",
                                  "password": "StrongPassword!404",
                                  "role": "STUDENT"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mfaRequired").value(true))
                .andExpect(jsonPath("$.enrollmentRequired").value(false))
                .andExpect(jsonPath("$.manualSecret").doesNotExist())
                .andExpect(jsonPath("$.qrCodeDataUrl").doesNotExist())
                .andExpect(jsonPath("$.otpauthUri").doesNotExist())
                .andReturn();
        assertThat(returningLogin.getResponse().getContentAsString()).doesNotContain(mfaSecret);

        // 3. Profile update attempting to tamper with branch MUST be denied (403 ACCESS_DENIED)
        mockMvc.perform(put("/api/profile/me")
                        .header("Authorization", "Bearer " + studentJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "branch": "Vijayawada"
                                }
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));

        // 4. Unauthenticated access to /uploads/** MUST be denied (403); CR_MEDIA_AUTH cookie passes auth gate
        mockMvc.perform(get("/uploads/nonexistent-proof.png"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/uploads/nonexistent-proof.png").cookie(mediaCookie))
                .andExpect(status().isNotFound());

        // 5. HTTPS forwarded requests emit Strict-Transport-Security (HSTS)
        mockMvc.perform(get("/api/health").header("X-Forwarded-Proto", "https"))
                .andExpect(status().isOk())
                .andExpect(header().string("Strict-Transport-Security", "max-age=31536000; includeSubDomains"));
    }

    @Test
    void uploadedMediaEnforcesOwnerBranchAndAdminAuthorization() throws Exception {
        // 1. Register Student A (Hyderabad)
        MvcResult regA = mockMvc.perform(post("/api/auth/register")
                        .header("X-Forwarded-For", "198.51.100.130")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Media Owner A",
                                  "rollNumber": "SEC-MED-501",
                                  "branch": "Hyderabad",
                                  "department": "CSE",
                                  "collegeEmail": "sec.media501@college.edu",
                                  "phoneNumber": "9777700501",
                                  "password": "StrongPassword!501",
                                  "confirmPassword": "StrongPassword!501",
                                  "role": "STUDENT"
                                }
                                """))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode nodeA = objectMapper.readTree(regA.getResponse().getContentAsString());
        MvcResult mfaA = mockMvc.perform(post("/api/auth/mfa/verify")
                        .header("X-Forwarded-For", "198.51.100.130")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "pendingToken", nodeA.get("pendingToken").asText(),
                                "code", totpService.generateCurrentCode(nodeA.get("manualSecret").asText())
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        String jwtA = objectMapper.readTree(mfaA.getResponse().getContentAsString()).get("accessToken").asText();

        // 2. Register Student B (Hyderabad) — different user, must NOT read Student A's attachment
        MvcResult regB = mockMvc.perform(post("/api/auth/register")
                        .header("X-Forwarded-For", "198.51.100.131")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Media Other B",
                                  "rollNumber": "SEC-MED-502",
                                  "branch": "Hyderabad",
                                  "department": "CSE",
                                  "collegeEmail": "sec.media502@college.edu",
                                  "phoneNumber": "9777700502",
                                  "password": "StrongPassword!502",
                                  "confirmPassword": "StrongPassword!502",
                                  "role": "STUDENT"
                                }
                                """))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode nodeB = objectMapper.readTree(regB.getResponse().getContentAsString());
        MvcResult mfaB = mockMvc.perform(post("/api/auth/mfa/verify")
                        .header("X-Forwarded-For", "198.51.100.131")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "pendingToken", nodeB.get("pendingToken").asText(),
                                "code", totpService.generateCurrentCode(nodeB.get("manualSecret").asText())
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        String jwtB = objectMapper.readTree(mfaB.getResponse().getContentAsString()).get("accessToken").asText();

        // 3. Student A uploads evidence PNG and creates a Hyderabad ticket referencing it
        MockMultipartFile evidence = new MockMultipartFile(
                "files", "private_evidence.png", "image/png", new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A});
        MvcResult uploadRes = mockMvc.perform(multipart("/api/uploads")
                        .file(evidence)
                        .header("Authorization", "Bearer " + jwtA))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode uploaded = objectMapper.readTree(uploadRes.getResponse().getContentAsString());
        String previewUrl = uploaded.get(0).get("previewUrl").asText();
        String attachmentsJson = uploadRes.getResponse().getContentAsString();

        mockMvc.perform(post("/api/complaints")
                        .header("Authorization", "Bearer " + jwtA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Confidential Lab Damage",
                                "location", "Block A Room 101",
                                "category", "Electrical",
                                "priority", "HIGH",
                                "description", "Testing authorized evidence access",
                                "attachmentsJson", attachmentsJson
                        ))))
                .andExpect(status().isOk());

        // 4. Student A (owner) CAN fetch their attachment
        mockMvc.perform(get(previewUrl)
                        .header("Authorization", "Bearer " + jwtA))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));

        // 5. Student B (different student) is DENIED (403 Forbidden)
        mockMvc.perform(get(previewUrl)
                        .header("Authorization", "Bearer " + jwtB))
                .andExpect(status().isForbidden());

        // 6. Cross-branch COMPLAINT_STAFF (Vijayawada) is DENIED (403 Forbidden)
        String vjaStaffJwt = jwtService.generateAccessToken(9991L, "vja.staff@campusresolve.local", "COMPLAINT_STAFF", "0004", "Vijayawada");
        mockMvc.perform(get(previewUrl)
                        .header("Authorization", "Bearer " + vjaStaffJwt))
                .andExpect(status().isForbidden());

        // 7. Same-branch COMPLAINT_STAFF (Hyderabad) IS allowed (200 OK)
        String hydStaffJwt = jwtService.generateAccessToken(9992L, "hyd.staff@campusresolve.local", "COMPLAINT_STAFF", "0003", "Hyderabad");
        mockMvc.perform(get(previewUrl)
                        .header("Authorization", "Bearer " + hydStaffJwt))
                .andExpect(status().isOk());

        // 8. ADMIN IS allowed (200 OK) and security-status confirms RSA-3072 OAEP self-test passes
        String adminJwt = jwtService.generateAccessToken(1L, "admin@campusresolve.local", "ADMIN", "ADMIN-001", "ALL");
        mockMvc.perform(get(previewUrl)
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/admin/security-status")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cryptoSelfTestPassed").value(true))
                .andExpect(jsonPath("$.transportCipher").value("Hybrid RSA-3072 OAEP (SHA-256) + AES-256-GCM (HYB1)"));
    }
}
