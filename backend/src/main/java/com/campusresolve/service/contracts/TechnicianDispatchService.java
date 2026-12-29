package com.campusresolve.service.contracts;

import com.campusresolve.entity.ComplaintTicket;
import com.campusresolve.security.JwtAuthenticationFilter.AuthenticatedUser;

import java.util.List;

/**
 * Interface Segregation Principle (ISP) contract for Complaint Staff / Technicians (CO2, CO3).
 */
public interface TechnicianDispatchService {

    record TransitionStatusCommand(
            String status,
            String resolutionNotes,
            String resolutionProofJson,
            String assignedStaffId,
            String assignedStaffName
    ) {}

    List<ComplaintTicket> listCampusComplaints(AuthenticatedUser actor, String campusZone, String branch, String status, String priority, String category, String search);
    ComplaintTicket assignUsingStrategy(String ticketCode, String strategyKey, AuthenticatedUser actor);
    ComplaintTicket transitionStatus(String ticketCode, AuthenticatedUser actor, TransitionStatusCommand command);
    String exportComplaintsCsv(AuthenticatedUser actor);
    List<String> availableAssignmentStrategies();
}
