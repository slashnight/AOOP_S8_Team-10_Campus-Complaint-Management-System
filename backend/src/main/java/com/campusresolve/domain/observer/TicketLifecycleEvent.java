package com.campusresolve.domain.observer;

import java.time.Instant;

/**
 * Immutable domain event broadcast to TicketLifecycleObservers on ticket transitions (CO3 — Observer Pattern).
 */
public record TicketLifecycleEvent(
        String ticketCode,
        String title,
        String previousStatus,
        String newStatus,
        Long reporterId,
        String reporterName,
        String assignedTechnicianName,
        String resolutionNotes,
        Instant occurredAt
) {}
