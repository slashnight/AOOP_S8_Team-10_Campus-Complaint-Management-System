package com.campusresolve.domain.strategy;

import com.campusresolve.domain.model.ComplaintCategory;
import com.campusresolve.entity.ComplaintTicket;
import com.campusresolve.entity.UserAccount;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Routes incoming complaints to an active technician whose branch/department matches
 * the ticket's ComplaintCategory, breaking ties by lowest active workload (CO3 — Strategy Pattern).
 */
@Component
public class CategoryMatchStrategy implements AssignmentStrategy {

    @Override
    public String strategyKey() {
        return "category";
    }

    @Override
    public Optional<UserAccount> selectTechnician(
            ComplaintTicket ticket,
            List<UserAccount> activeTechnicians,
            Map<Long, Long> activeWorkloadByTechnicianId) {
        ComplaintCategory category = ComplaintCategory.fromLabel(ticket.getCategory());
        Comparator<UserAccount> byLowestLoad =
                Comparator.comparingLong(t -> activeWorkloadByTechnicianId.getOrDefault(t.getId(), 0L));

        Optional<UserAccount> matched = activeTechnicians.stream()
                .filter(UserAccount::isActive)
                .filter(t -> category.matchesDepartmentOrBranch(t.getDepartment(), t.getBranch()))
                .min(byLowestLoad);

        return matched.isPresent()
                ? matched
                : activeTechnicians.stream().filter(UserAccount::isActive).min(byLowestLoad);
    }
}
