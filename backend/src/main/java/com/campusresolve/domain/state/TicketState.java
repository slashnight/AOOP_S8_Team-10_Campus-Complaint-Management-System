package com.campusresolve.domain.state;

import com.campusresolve.domain.model.ResolutionRecord;
import com.campusresolve.entity.ComplaintTicket;
import com.campusresolve.entity.UserAccount;

/**
 * State Pattern interface (CO1, CO3):
 * Dedicated state classes replace procedural if-else status checks and
 * enforce legal ticket lifecycle transitions (preventing closed tickets from being edited or rolled back).
 */
public interface TicketState {
    String statusName();
    void assign(ComplaintTicket ticket, UserAccount technician);
    void startProgress(ComplaintTicket ticket, UserAccount technician);
    void resolve(ComplaintTicket ticket, ResolutionRecord resolution, UserAccount technician);
}
