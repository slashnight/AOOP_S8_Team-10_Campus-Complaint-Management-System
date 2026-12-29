package com.campusresolve.controller;

import com.campusresolve.security.CredentialCryptoService;
import com.campusresolve.security.JwtService;
import com.campusresolve.security.SecurityShieldFilter;
import com.campusresolve.service.contracts.AdminGovernanceService;
import com.campusresolve.service.contracts.AdminGovernanceService.ProvisionUserCommand;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Thin Admin REST Controller depending on AdminGovernanceService interface (SRP + ISP + DIP).
 */
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final AdminGovernanceService governanceService;
    private final CredentialCryptoService cryptoService;
    private final JwtService jwtService;
    private final SecurityShieldFilter securityShieldFilter;
    private final ObjectMapper objectMapper;

    public record EncryptedProvisionRequest(
            String encryptedPayload,
            String targetType,
            String name,
            String idOrSerial,
            String email,
            String branch,
            String department,
            String phoneNumber,
            String secretOrPassword
    ) {}

    public AdminController(
            AdminGovernanceService governanceService,
            CredentialCryptoService cryptoService,
            JwtService jwtService,
            SecurityShieldFilter securityShieldFilter,
            ObjectMapper objectMapper) {
        this.governanceService = governanceService;
        this.cryptoService = cryptoService;
        this.jwtService = jwtService;
        this.securityShieldFilter = securityShieldFilter;
        this.objectMapper = objectMapper;
    }

    @GetMapping("/analytics")
    public ResponseEntity<Map<String, Object>> getAnalytics(
            @RequestParam(required = false, defaultValue = "ALL") String campusZone) {
        return ResponseEntity.ok(governanceService.getCampusAnalytics(campusZone));
    }

    @PostMapping("/audit")
    public ResponseEntity<Map<String, Object>> generateAudit() {
        return ResponseEntity.ok(governanceService.generateComplianceAudit());
    }

    @GetMapping("/users")
    public ResponseEntity<Map<String, Object>> listVaultUsers() {
        return ResponseEntity.ok(governanceService.getVaultCredentialsSummary());
    }

    /**
     * Admin-only live cryptographic & intrusion shield health report (never leaks any key material).
     */
    @GetMapping("/security-status")
    public ResponseEntity<Map<String, Object>> getSecurityStatus() {
        boolean cryptoSelfTestOk = cryptoService.verifyCryptographicSelfTest();
        int jwtBits = jwtService.getSigningKeyBitLength();
        Map<String, Object> report = new java.util.LinkedHashMap<>();
        report.put("cryptoSelfTestPassed", cryptoSelfTestOk);
        report.put("atRestCipher", "AES-256-GCM (PBKDF2-HMAC-SHA256 65,536 rounds)");
        report.put("transportCipher", "Hybrid RSA-3072 OAEP (SHA-256) + AES-256-GCM (HYB1)");
        report.put("passwordHash", "BCrypt (cost 12)");
        report.put("jwtSigningKeyBits", jwtBits);
        report.put("jwtKeyStrengthOk", jwtBits >= 256);
        report.put("adminSessionTtlMinutes", jwtService.getAdminExpirationMs() / 60_000L);
        report.put("usingDefaultCryptoSecret", cryptoService.isUsingDefaultMasterSecret());
        report.put("usingDefaultJwtSecret", jwtService.isUsingDefaultSecret());
        report.put("blockedIntrusionCount", securityShieldFilter.getBlockedIntrusionCount());
        report.put("authRequestsPerMinuteLimit", securityShieldFilter.getAuthRequestsPerMinute());
        report.put("registerRequestsPerMinuteLimit", securityShieldFilter.getRegisterRequestsPerMinute());
        report.put("maxConcurrentAuthPerIp", securityShieldFilter.getMaxConcurrentAuthPerIp());
        report.put("adminCreationLocked", true);
        report.put("canaryHoneytokensActive", true);
        report.put("checkedAt", java.time.Instant.now().toString());
        return ResponseEntity.ok(report);
    }

    @PostMapping("/users")
    public ResponseEntity<Map<String, Object>> provisionUser(@RequestBody EncryptedProvisionRequest req) {
        ProvisionUserCommand cmd;
        if (req.encryptedPayload() != null && !req.encryptedPayload().isBlank()) {
            try {
                String json = cryptoService.decryptRsaOaepPayload(req.encryptedPayload().trim());
                JsonNode node = objectMapper.readTree(json);
                cmd = new ProvisionUserCommand(
                        node.path("targetType").asText(""),
                        node.path("name").asText(""),
                        node.path("idOrSerial").asText(""),
                        node.path("email").asText(""),
                        node.path("branch").asText(""),
                        node.path("department").asText(""),
                        node.path("phoneNumber").asText(""),
                        node.path("secretOrPassword").asText("")
                );
            } catch (Exception e) {
                throw new IllegalArgumentException("Invalid RSA-OAEP encrypted provisioning payload.");
            }
        } else {
            cmd = new ProvisionUserCommand(
                    req.targetType(),
                    req.name(),
                    req.idOrSerial(),
                    req.email(),
                    req.branch(),
                    req.department(),
                    req.phoneNumber(),
                    req.secretOrPassword()
            );
        }
        return ResponseEntity.ok(governanceService.provisionEncryptedUser(cmd));
    }
}
