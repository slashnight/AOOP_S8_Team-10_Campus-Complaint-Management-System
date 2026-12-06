package com.campusresolve.service.contracts;

import java.util.Map;

/**
 * Interface Segregation Principle (ISP) contract for Sovereign Admin governance & analytics (CO2, CO3).
 */
public interface AdminGovernanceService {
    Map<String, Object> getCampusAnalytics(String campusZone);
    Map<String, Object> generateComplianceAudit();
}
