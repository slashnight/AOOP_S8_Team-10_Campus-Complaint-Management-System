package com.campusresolve.domain.observer;

import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Decoupled Observer that automatically dispatches automated notifications to Students & Teachers
 * whenever their complaint changes state (ASSIGNED, IN_PROGRESS, RESOLVED) (CO3 — Observer Pattern).
 */
@Component
public class StudentNotificationObserver implements TicketLifecycleObserver {

    public record ReporterNotification(
            String ticketCode,
            String title,
            String status,
            String message,
            Instant timestamp
    ) {}

    private static final int MAX_NOTIFICATIONS_PER_REPORTER = 100;

    private final ConcurrentHashMap<Long, CopyOnWriteArrayList<ReporterNotification>> notificationsByReporter =
            new ConcurrentHashMap<>();

    @Override
    public void onTicketEvent(TicketLifecycleEvent event) {
        if (event.reporterId() == null) return;
        String msg = switch (event.newStatus()) {
            case "RESOLVED" -> "Work Completed! Management finished \"" + event.title() + "\" ("
                    + event.ticketCode() + "). View resolution notes & photo/video proof on your dashboard.";
            case "IN_PROGRESS" -> "Technician " + (event.assignedTechnicianName() != null ? event.assignedTechnicianName() : "Staff")
                    + " started working on \"" + event.title() + "\" (" + event.ticketCode() + ").";
            default -> "Complaint " + event.ticketCode() + " (\"" + event.title() + "\") has been assigned to "
                    + (event.assignedTechnicianName() != null ? event.assignedTechnicianName() : "Complaint Management Staff") + ".";
        };
        CopyOnWriteArrayList<ReporterNotification> list = notificationsByReporter
                .computeIfAbsent(event.reporterId(), id -> new CopyOnWriteArrayList<>());
        list.add(0, new ReporterNotification(event.ticketCode(), event.title(), event.newStatus(), msg, event.occurredAt()));
        while (list.size() > MAX_NOTIFICATIONS_PER_REPORTER) {
            list.remove(list.size() - 1);
        }
    }

    public List<ReporterNotification> getNotificationsForReporter(Long reporterId) {
        if (reporterId == null) return List.of();
        return List.copyOf(notificationsByReporter.getOrDefault(reporterId, new CopyOnWriteArrayList<>()));
    }

    public void acknowledgeTicketForReporter(Long reporterId, String ticketCode) {
        if (reporterId == null || ticketCode == null) return;
        CopyOnWriteArrayList<ReporterNotification> list = notificationsByReporter.get(reporterId);
        if (list != null) {
            list.removeIf(n -> ticketCode.equalsIgnoreCase(n.ticketCode()));
        }
    }
}
