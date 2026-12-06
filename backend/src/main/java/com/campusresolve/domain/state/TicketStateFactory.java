package com.campusresolve.domain.state;

import java.util.Locale;

/**
 * Resolves the active TicketState implementation for a persisted ticket status (CO3).
 */
public final class TicketStateFactory {

    private static final TicketState REGISTERED = new RegisteredState();
    private static final TicketState ASSIGNED = new AssignedState();
    private static final TicketState IN_PROGRESS = new InProgressState();
    private static final TicketState RESOLVED = new ResolvedState();

    private TicketStateFactory() {}

    public static TicketState forStatus(String status) {
        if (status == null || status.isBlank()) {
            return REGISTERED;
        }
        return switch (status.trim().toUpperCase(Locale.ROOT)) {
            case "REGISTERED" -> REGISTERED;
            case "ASSIGNED" -> ASSIGNED;
            case "IN_PROGRESS" -> IN_PROGRESS;
            case "RESOLVED" -> RESOLVED;
            default -> throw new IllegalArgumentException("Unsupported ticket status: " + status);
        };
    }
}
