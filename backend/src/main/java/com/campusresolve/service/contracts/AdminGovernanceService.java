package com.campusresolve.service.contracts;

import java.util.Map;

/**
 * Interface Segregation Principle (ISP) contract for Sovereign Admin governance, non-admin user provisioning & analytics (CO2, CO3).
 */
public interface AdminGovernanceService {

    record ProvisionUserCommand(
            String targetType,
            String name,
            String idOrSerial,
            String email,
            String branch,
            String department,
            String phoneNumber,
            String secretOrPassword
    ) {}

    Map<String, Object> getCampusAnalytics(String campusZone);

    Map<String, Object> generateComplianceAudit();

    Map<String, Object> provisionEncryptedUser(ProvisionUserCommand cmd);

    Map<String, Object> getVaultCredentialsSummary();
}
