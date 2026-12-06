package com.campusresolve.domain.strategy;

import com.campusresolve.entity.ComplaintTicket;
import com.campusresolve.entity.UserAccount;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Spring IoC router selecting an AssignmentStrategy at runtime (CO3 — OCP + DIP + DI).
 */
@Component
public class TechnicianAssignmentRouter {

    private final Map<String, AssignmentStrategy> strategiesByKey;

    public TechnicianAssignmentRouter(List<AssignmentStrategy> strategies) {
        this.strategiesByKey = strategies.stream()
                .collect(Collectors.toMap(
                        s -> s.strategyKey().toLowerCase(Locale.ROOT),
                        Function.identity()
                ));
    }

    public Optional<UserAccount> route(
            String strategyKey,
            ComplaintTicket ticket,
            List<UserAccount> activeTechnicians,
            Map<Long, Long> workloadMap) {
        String key = (strategyKey == null || strategyKey.isBlank())
                ? "category"
                : strategyKey.trim().toLowerCase(Locale.ROOT);
        AssignmentStrategy strategy = strategiesByKey.getOrDefault(key, strategiesByKey.get("workload"));
        if (strategy == null) {
            return activeTechnicians.stream().filter(UserAccount::isActive).findFirst();
        }
        return strategy.selectTechnician(ticket, activeTechnicians, workloadMap);
    }

    public List<String> availableStrategies() {
        return strategiesByKey.keySet().stream().sorted().toList();
    }
}
