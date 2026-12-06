package com.campusresolve.domain.strategy;

import com.campusresolve.entity.ComplaintTicket;
import com.campusresolve.entity.UserAccount;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Routes incoming complaints to the active technician with the fewest open tickets (CO3 — Strategy Pattern).
 */
@Component
public class WorkloadBasedStrategy implements AssignmentStrategy {

    @Override
    public String strategyKey() {
        return "workload";
    }

    @Override
    public Optional<UserAccount> selectTechnician(
            ComplaintTicket ticket,
            List<UserAccount> activeTechnicians,
            Map<Long, Long> activeWorkloadByTechnicianId) {
        return activeTechnicians.stream()
                .filter(UserAccount::isActive)
                .min(Comparator.comparingLong(t -> activeWorkloadByTechnicianId.getOrDefault(t.getId(), 0L)));
    }
}
