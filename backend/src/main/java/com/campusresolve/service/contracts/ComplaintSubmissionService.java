package com.campusresolve.service.contracts;

import com.campusresolve.domain.observer.StudentNotificationObserver.ReporterNotification;
import com.campusresolve.entity.ComplaintTicket;
import com.campusresolve.security.JwtAuthenticationFilter.AuthenticatedUser;

import java.util.List;

/**
 * Interface Segregation Principle (ISP) contract for Student & Teacher complaint submission (CO2, CO3).
 */
public interface ComplaintSubmissionService {

    record SubmitComplaintCommand(
            String title,
            String location,
            String description,
            String campusZone,
            String category,
            String priority,
            String attachmentsJson,
            String assignmentStrategy
    ) {}

    ComplaintClassifier.ClassificationResult previewClassification(String title, String description, String location);
    ComplaintTicket submitComplaint(AuthenticatedUser reporter, SubmitComplaintCommand command);
    List<ComplaintTicket> listMyComplaints(AuthenticatedUser reporter, String status, String priority, String category, String search);
    List<ReporterNotification> getMyNotifications(AuthenticatedUser reporter);
    ComplaintTicket acknowledgeResolvedNotification(AuthenticatedUser reporter, String ticketCode);
}
