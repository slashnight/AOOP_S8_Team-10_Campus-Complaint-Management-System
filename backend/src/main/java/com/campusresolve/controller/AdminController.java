package com.campusresolve.controller;

import com.campusresolve.service.contracts.AdminGovernanceService;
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

    public AdminController(AdminGovernanceService governanceService) {
        this.governanceService = governanceService;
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
}
