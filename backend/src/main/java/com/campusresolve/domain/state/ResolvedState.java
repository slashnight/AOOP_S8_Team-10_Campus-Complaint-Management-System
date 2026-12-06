package com.campusresolve.domain.state;

import com.campusresolve.domain.model.ResolutionRecord;
import com.campusresolve.entity.ComplaintTicket;
import com.campusresolve.entity.UserAccount;
import com.campusresolve.exception.IllegalTicketStateException;

/**
 * Terminal immutable state (CO1 — Eliminating Illegal States, CO3 — State Pattern):
 * Closed/resolved complaints cannot be edited, reassigned, or rolled back.
 */
public final class ResolvedState implements TicketState {

    @Override
    public String statusName() {
        return "RESOLVED";
    }

    @Override
    public void assign(ComplaintTicket ticket, UserAccount technician) {
        throw closedException(ticket, "ASSIGN / ROLLBACK");
    }

    @Override
    public void startProgress(ComplaintTicket ticket, UserAccount technician) {
        throw closedException(ticket, "REOPEN / IN_PROGRESS");
    }

    @Override
    public void resolve(ComplaintTicket ticket, ResolutionRecord resolution, UserAccount technician) {
        throw closedException(ticket, "EDIT_RESOLUTION");
    }

    private IllegalTicketStateException closedException(ComplaintTicket ticket, String action) {
        return new IllegalTicketStateException(
                ticket.getTicketCode(),
                statusName(),
                action,
                "Complaint " + ticket.getTicketCode() + " is already RESOLVED and locked. Closed complaints cannot be edited or rolled back.");
    }
}
