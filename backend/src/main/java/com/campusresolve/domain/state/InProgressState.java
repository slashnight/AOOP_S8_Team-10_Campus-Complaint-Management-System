package com.campusresolve.domain.state;

import com.campusresolve.domain.model.ResolutionRecord;
import com.campusresolve.entity.ComplaintTicket;
import com.campusresolve.entity.UserAccount;

/**
 * State representing active technician work in progress (CO3 — State Pattern).
 */
public final class InProgressState implements TicketState {

    @Override
    public String statusName() {
        return "IN_PROGRESS";
    }

    @Override
    public void assign(ComplaintTicket ticket, UserAccount technician) {
        // Allows pausing active work back to ASSIGNED
        if (technician != null) {
            ticket.applyTechnicianAssignment(technician);
        }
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
        if (technician != null) {
            ticket.applyTechnicianAssignment(technician);
        }
        ticket.applyVerifiedResolution(resolution);
        ticket.transitionStatusInternal("RESOLVED");
    }
}
