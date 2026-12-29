package com.campusresolve.controller;

import com.campusresolve.domain.observer.StudentNotificationObserver.ReporterNotification;
import com.campusresolve.entity.ComplaintTicket;
import com.campusresolve.security.JwtAuthenticationFilter.AuthenticatedUser;
import com.campusresolve.service.contracts.ComplaintClassifier;
import com.campusresolve.service.contracts.ComplaintSubmissionService;
import com.campusresolve.service.contracts.ComplaintSubmissionService.SubmitComplaintCommand;
import com.campusresolve.service.contracts.TechnicianDispatchService;
import com.campusresolve.service.contracts.TechnicianDispatchService.TransitionStatusCommand;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Thin REST Controller adhering to SRP, ISP & DIP (CO2, CO3, CO6):
 * Delegates Student/Teacher actions to ComplaintSubmissionService and
 * Technician/Admin actions to TechnicianDispatchService.
 */
@RestController
@RequestMapping("/api/complaints")
public class ComplaintController {

    private final ComplaintSubmissionService submissionService;
    private final TechnicianDispatchService dispatchService;

    public ComplaintController(
            ComplaintSubmissionService submissionService,
            TechnicianDispatchService dispatchService) {
        this.submissionService = submissionService;
        this.dispatchService = dispatchService;
    }

    public record ClassifyRequest(String title, String description, String location) {}

    public record CreateComplaintRequest(
            @NotBlank(message = "Title is required") String title,
            @NotBlank(message = "Location is required") String location,
            @NotBlank(message = "Description is required") String description,
            String campusZone,
            String category,
            String priority,
            String attachmentsJson,
            String assignmentStrategy
    ) {}

    public record UpdateStatusRequest(
            @NotBlank(message = "Status is required") String status,
            String resolutionNotes,
            String resolutionProofJson,
            String assignedStaffId,
            String assignedStaffName
    ) {}

    @PostMapping("/classify")
    public ResponseEntity<ComplaintClassifier.ClassificationResult> classifyPreview(@RequestBody ClassifyRequest req) {
        return ResponseEntity.ok(submissionService.previewClassification(req.title(), req.description(), req.location()));
    }

    @GetMapping
    public ResponseEntity<List<ComplaintTicket>> listComplaints(
            @AuthenticationPrincipal AuthenticatedUser auth,
            @RequestParam(required = false) String campusZone,
            @RequestParam(required = false) String branch,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String priority,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String search,
            @RequestParam(required = false, defaultValue = "false") boolean mineOnly) {

        if (mineOnly || "STUDENT".equals(auth.role()) || "TEACHER".equals(auth.role())) {
            return ResponseEntity.ok(submissionService.listMyComplaints(auth, status, priority, category, search));
        }
        return ResponseEntity.ok(dispatchService.listCampusComplaints(auth, campusZone, branch, status, priority, category, search));
    }

    @GetMapping("/notifications")
    public ResponseEntity<List<ReporterNotification>> getNotifications(
            @AuthenticationPrincipal AuthenticatedUser auth) {
        return ResponseEntity.ok(submissionService.getMyNotifications(auth));
    }

    @PostMapping("/{ticketCode}/acknowledge")
    public ResponseEntity<ComplaintTicket> acknowledgeNotification(
            @PathVariable String ticketCode,
            @AuthenticationPrincipal AuthenticatedUser auth) {
        return ResponseEntity.ok(submissionService.acknowledgeResolvedNotification(auth, ticketCode));
    }

    @GetMapping("/strategies")
    public ResponseEntity<Map<String, Object>> getAssignmentStrategies() {
        return ResponseEntity.ok(Map.of("strategies", dispatchService.availableAssignmentStrategies()));
    }

    @PostMapping
    public ResponseEntity<ComplaintTicket> createComplaint(
            @AuthenticationPrincipal AuthenticatedUser auth,
            @Valid @RequestBody CreateComplaintRequest req) {
        SubmitComplaintCommand cmd = new SubmitComplaintCommand(
                req.title(),
                req.location(),
                req.description(),
                req.campusZone(),
                req.category(),
                req.priority(),
                req.attachmentsJson(),
                req.assignmentStrategy()
        );
        return ResponseEntity.ok(submissionService.submitComplaint(auth, cmd));
    }

    @PostMapping("/{ticketCode}/assign")
    public ResponseEntity<ComplaintTicket> assignWithStrategy(
            @PathVariable String ticketCode,
            @AuthenticationPrincipal AuthenticatedUser auth,
            @RequestParam(required = false, defaultValue = "workload") String strategy) {
        return ResponseEntity.ok(dispatchService.assignUsingStrategy(ticketCode, strategy, auth));
    }

    @PatchMapping("/{ticketCode}/status")
    public ResponseEntity<ComplaintTicket> updateStatus(
            @PathVariable String ticketCode,
            @AuthenticationPrincipal AuthenticatedUser auth,
            @Valid @RequestBody UpdateStatusRequest req) {
        TransitionStatusCommand cmd = new TransitionStatusCommand(
                req.status(),
                req.resolutionNotes(),
                req.resolutionProofJson(),
                req.assignedStaffId(),
                req.assignedStaffName()
        );
        return ResponseEntity.ok(dispatchService.transitionStatus(ticketCode, auth, cmd));
    }

    @GetMapping("/export/csv")
    public ResponseEntity<String> exportCsv(@AuthenticationPrincipal AuthenticatedUser auth) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=campusresolve-complaints.csv")
                .contentType(MediaType.parseMediaType("text/csv"))
                .body(dispatchService.exportComplaintsCsv(auth));
    }
}
