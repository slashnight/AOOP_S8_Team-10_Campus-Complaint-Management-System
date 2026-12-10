package com.campusresolve.controller;

import com.campusresolve.security.CredentialCryptoService;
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
            ObjectMapper objectMapper) {
        this.governanceService = governanceService;
        this.cryptoService = cryptoService;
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
