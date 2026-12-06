package com.campusresolve.domain.strategy;

import com.campusresolve.entity.ComplaintTicket;
import com.campusresolve.entity.UserAccount;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Strategy Pattern interface (CO2, CO3):
 * Allows runtime-swappable technician routing algorithms without modifying complaint workflow logic (OCP).
 */
public interface AssignmentStrategy {
    String strategyKey();
    Optional<UserAccount> selectTechnician(
            ComplaintTicket ticket,
            List<UserAccount> activeTechnicians,
            Map<Long, Long> activeWorkloadByTechnicianId
    );
}
