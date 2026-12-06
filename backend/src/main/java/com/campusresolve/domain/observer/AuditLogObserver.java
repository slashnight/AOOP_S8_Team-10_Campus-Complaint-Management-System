package com.campusresolve.domain.observer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Observer logging structured ticket lifecycle transitions for auditability (CO3, CO6).
 */
@Component
public class AuditLogObserver implements TicketLifecycleObserver {

    private static final Logger log = LoggerFactory.getLogger(AuditLogObserver.class);

    @Override
    public void onTicketEvent(TicketLifecycleEvent event) {
        log.info("[AUDIT] Ticket={} transition {} -> {} | reporter={} | technician={}",
                event.ticketCode(),
                event.previousStatus(),
                event.newStatus(),
                event.reporterName(),
                event.assignedTechnicianName());
    }
}
