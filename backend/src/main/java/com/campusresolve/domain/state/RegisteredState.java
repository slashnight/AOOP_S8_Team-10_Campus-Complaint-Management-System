package com.campusresolve.domain.state;

import com.campusresolve.domain.model.ResolutionRecord;
import com.campusresolve.entity.ComplaintTicket;
import com.campusresolve.entity.UserAccount;
import com.campusresolve.exception.IllegalTicketStateException;

/**
 * Initial state when a complaint is registered prior to technician assignment (CO3 — State Pattern).
 */
public final class RegisteredState implements TicketState {

    @Override
    public String statusName() {
        return "REGISTERED";
    }

    @Override
    public void assign(ComplaintTicket ticket, UserAccount technician) {
        ticket.applyTechnicianAssignment(technician);
        ticket.transitionStatusInternal("ASSIGNED");
    }

    @Override
    public void startProgress(ComplaintTicket ticket, UserAccount technician) {
        if (technician != null) {
            ticket.applyTechnicianAssignment(technician);
        }
        ticket.transitionStatusInternal("IN_PROGRESS");
    }

    @Override
    public void resolve(ComplaintTicket ticket, ResolutionRecord resolution, UserAccount technician) {
        throw new IllegalTicketStateException(
                ticket.getTicketCode(),
                statusName(),
                "RESOLVE",
                "Ticket must be assigned to a technician before it can be resolved.");
    }
}
