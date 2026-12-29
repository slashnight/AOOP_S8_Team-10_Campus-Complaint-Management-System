package com.campusresolve.service;

import com.campusresolve.domain.model.ResolutionRecord;
import com.campusresolve.domain.observer.StudentNotificationObserver;
import com.campusresolve.domain.observer.StudentNotificationObserver.ReporterNotification;
import com.campusresolve.domain.observer.TicketLifecycleEvent;
import com.campusresolve.domain.observer.TicketLifecycleObserver;
import com.campusresolve.domain.strategy.TechnicianAssignmentRouter;
import com.campusresolve.entity.ComplaintTicket;
import com.campusresolve.entity.Role;
import com.campusresolve.entity.UserAccount;
import com.campusresolve.exception.ResourceNotFoundException;
import com.campusresolve.repository.ComplaintTicketRepository;
import com.campusresolve.repository.UserAccountRepository;
import com.campusresolve.security.EncryptedDataVaultService;
import com.campusresolve.security.JwtAuthenticationFilter.AuthenticatedUser;
import com.campusresolve.service.contracts.ComplaintClassifier;
import com.campusresolve.service.contracts.ComplaintSubmissionService;
import com.campusresolve.service.contracts.TechnicianDispatchService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Core Domain Workflow Service implementing segregated ISP contracts (CO2, CO3, CO5):
 * - Uses Spring IoC Dependency Injection for Classifier (DIP), AssignmentRouter (Strategy),
 *   and TicketLifecycleObservers (Observer).
 * - Enforces State Pattern transitions on ComplaintTicket (CO1, CO3).
 * - Guarantees atomic persistence of technician assignment & status updates via @Transactional (CO5).
 */
@Service
public class ComplaintWorkflowService implements ComplaintSubmissionService, TechnicianDispatchService {

    private final ComplaintTicketRepository ticketRepo;
    private final UserAccountRepository userRepo;
    private final ComplaintClassifier classifier;
    private final TechnicianAssignmentRouter assignmentRouter;
    private final List<TicketLifecycleObserver> lifecycleObservers;
    private final StudentNotificationObserver notificationObserver;
    private final EncryptedDataVaultService vaultService;
    private final ObjectMapper objectMapper;

    public ComplaintWorkflowService(
            ComplaintTicketRepository ticketRepo,
            UserAccountRepository userRepo,
            ComplaintClassifier classifier,
            TechnicianAssignmentRouter assignmentRouter,
            List<TicketLifecycleObserver> lifecycleObservers,
            StudentNotificationObserver notificationObserver,
            EncryptedDataVaultService vaultService,
            ObjectMapper objectMapper) {
        this.ticketRepo = ticketRepo;
        this.userRepo = userRepo;
        this.classifier = classifier;
        this.assignmentRouter = assignmentRouter;
        this.lifecycleObservers = lifecycleObservers;
        this.notificationObserver = notificationObserver;
        this.vaultService = vaultService;
        this.objectMapper = objectMapper;
    }

    @Override
    public ComplaintClassifier.ClassificationResult previewClassification(String title, String description, String location) {
        return classifier.classify(title, description, location);
    }

    @Override
    @Transactional
    public ComplaintTicket submitComplaint(AuthenticatedUser auth, SubmitComplaintCommand cmd) {
        UserAccount reporter = userRepo.findById(auth.userId()).orElse(null);
        var classified = classifier.classify(cmd.title(), cmd.description(), cmd.location());

        ComplaintTicket ticket = new ComplaintTicket();
        ticket.setTicketCode("TICK-" + ThreadLocalRandom.current().nextInt(8100, 9999));
        ticket.setTitle(cmd.title().trim());
        ticket.setLocation(cmd.location().trim());
        ticket.setCampusZone(cmd.campusZone() != null && !cmd.campusZone().isBlank()
                ? cmd.campusZone().trim().toUpperCase(Locale.ROOT) : "NORTH");
        ticket.setDescription(cmd.description().trim());
        ticket.setCategory(cmd.category() != null && !cmd.category().isBlank()
                ? cmd.category().trim() : classified.category());
        ticket.setPriority(cmd.priority() != null && !cmd.priority().isBlank()
                ? cmd.priority().trim().toUpperCase(Locale.ROOT) : classified.priority());
        ticket.setStatus("REGISTERED");
        ticket.setSlaRemaining(classified.slaRemaining());
        ticket.setAttachmentsJson(cmd.attachmentsJson());

        try {
            ticket.setAiSuggestedSteps(objectMapper.writeValueAsString(classified.suggestedSteps()));
        } catch (JsonProcessingException e) {
            ticket.setAiSuggestedSteps("[]");
        }

        if (reporter != null) {
            ticket.setReporterId(reporter.getId());
            ticket.setReporterName(reporter.getName());
            ticket.setReporterEmail(reporter.getCollegeEmail());
            ticket.setBranch(reporter.getBranch() != null && !reporter.getBranch().isBlank() ? reporter.getBranch().trim() : "General");
            ticket.setReporterRole(reporter.getRole().name() + " • " + reporter.getDepartment() + " (" + reporter.getRollNumber() + ")");
            ticket.setReporterContact((reporter.getPhoneNumber() != null ? reporter.getPhoneNumber() : "") + " • " + reporter.getCollegeEmail());
        } else {
            ticket.setReporterId(auth.userId());
            ticket.setReporterName(auth.email());
            ticket.setReporterEmail(auth.email());
            ticket.setBranch(auth.branch() != null && !auth.branch().isBlank() ? auth.branch().trim() : "General");
            ticket.setReporterRole(auth.role());
        }

        // Route via Strategy Pattern & transition REGISTERED -> ASSIGNED via State Pattern atomically
        String prevStatus = ticket.getStatus();
        Optional<UserAccount> selectedTech = selectTechnician(ticket, cmd.assignmentStrategy());
        ticket.assignTo(selectedTech.orElse(null));

        ComplaintTicket saved = ticketRepo.saveAndFlush(ticket);
        publishEvent(saved, prevStatus);
        return saved;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ComplaintTicket> listMyComplaints(AuthenticatedUser reporter, String status, String priority, String category, String search) {
        List<ComplaintTicket> tickets = ticketRepo.findByReporterIdOrderByCreatedAtDesc(reporter.userId());
        return applyFilters(tickets, status, priority, category, search);
    }

    @Override
    public List<ReporterNotification> getMyNotifications(AuthenticatedUser reporter) {
        return notificationObserver.getNotificationsForReporter(reporter.userId());
    }

    @Override
    @Transactional
    public ComplaintTicket acknowledgeResolvedNotification(AuthenticatedUser reporter, String ticketCode) {
        ComplaintTicket ticket = ticketRepo.findByTicketCode(ticketCode)
                .orElseThrow(() -> new ResourceNotFoundException("Complaint ticket not found: " + ticketCode));
        if (ticket.getReporterId() == null || !ticket.getReporterId().equals(reporter.userId())) {
            throw new org.springframework.security.access.AccessDeniedException("Only the reporting user can acknowledge this notification.");
        }
        ticket.markReporterNotificationSeen();
        ComplaintTicket saved = ticketRepo.saveAndFlush(ticket);
        notificationObserver.acknowledgeTicketForReporter(reporter.userId(), ticketCode);
        vaultService.syncToEncryptedFile();
        return saved;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ComplaintTicket> listCampusComplaints(
            AuthenticatedUser actor, String campusZone, String branch,
            String status, String priority, String category, String search) {
        List<ComplaintTicket> tickets = (campusZone != null && !campusZone.isBlank() && !"ALL".equalsIgnoreCase(campusZone))
                ? ticketRepo.findByCampusZoneOrderByCreatedAtDesc(campusZone.toUpperCase(Locale.ROOT))
                : ticketRepo.findAllByOrderByCreatedAtDesc();

        // Strict Branch Isolation (fail-closed): Complaint Staff ONLY see their own branch's complaints; Admin sees ALL branches
        if (actor != null && "COMPLAINT_STAFF".equals(actor.role())) {
            String staffBranch = resolveStaffBranch(actor);
            if (staffBranch == null || staffBranch.isBlank()) {
                return List.of();
            }
            tickets = tickets.stream()
                    .filter(t -> t.getBranch() != null && t.getBranch().trim().equalsIgnoreCase(staffBranch.trim()))
                    .toList();
        } else if (branch != null && !branch.isBlank() && !"ALL".equalsIgnoreCase(branch)) {
            String requestedBranch = branch.trim();
            tickets = tickets.stream()
                    .filter(t -> t.getBranch() != null && t.getBranch().trim().equalsIgnoreCase(requestedBranch))
                    .toList();
        }

        return applyFilters(tickets, status, priority, category, search);
    }

    private String resolveStaffBranch(AuthenticatedUser actor) {
        if (actor.branch() != null && !actor.branch().isBlank()) {
            return actor.branch().trim();
        }
        return userRepo.findById(actor.userId())
                .map(UserAccount::getBranch)
                .filter(b -> b != null && !b.isBlank())
                .map(String::trim)
                .orElse(null);
    }

    @Override
    @Transactional
    public ComplaintTicket assignUsingStrategy(String ticketCode, String strategyKey, AuthenticatedUser actor) {
        ComplaintTicket ticket = ticketRepo.findByTicketCode(ticketCode)
                .orElseThrow(() -> new ResourceNotFoundException("Complaint ticket not found: " + ticketCode));

        enforceStaffBranchAccess(actor, ticket);

        String prevStatus = ticket.getStatus();
        UserAccount selected = selectTechnician(ticket, strategyKey)
                .orElseThrow(() -> new ResourceNotFoundException("No active Complaint Staff / Technician available for assignment."));

        ticket.assignTo(selected);
        ComplaintTicket saved = ticketRepo.saveAndFlush(ticket);
        publishEvent(saved, prevStatus);
        return saved;
    }

    @Override
    @Transactional
    public ComplaintTicket transitionStatus(String ticketCode, AuthenticatedUser actor, TransitionStatusCommand cmd) {
        ComplaintTicket ticket = ticketRepo.findByTicketCode(ticketCode)
                .orElseThrow(() -> new ResourceNotFoundException("Complaint ticket not found: " + ticketCode));

        enforceStaffBranchAccess(actor, ticket);

        String previousStatus = ticket.getStatus();
        String targetStatus = cmd.status().trim().toUpperCase(Locale.ROOT);
        UserAccount actorTech = actor != null ? userRepo.findById(actor.userId()).orElse(null) : null;

        switch (targetStatus) {
            case "ASSIGNED" -> ticket.assignTo(actorTech);
            case "IN_PROGRESS" -> ticket.startProgress(actorTech);
            case "RESOLVED" -> {
                ResolutionRecord verified = ResolutionRecord.verified(cmd.resolutionNotes(), cmd.resolutionProofJson());
                ticket.resolveWith(verified, actorTech);
            }
            default -> throw new IllegalArgumentException("Unsupported target ticket status: " + targetStatus);
        }

        if (cmd.assignedStaffName() != null && !cmd.assignedStaffName().isBlank()) {
            ticket.setAssignedStaffName(cmd.assignedStaffName().trim());
        }
        if (cmd.assignedStaffId() != null && !cmd.assignedStaffId().isBlank()) {
            ticket.setAssignedStaffId(cmd.assignedStaffId().trim());
        }

        ComplaintTicket saved = ticketRepo.saveAndFlush(ticket);
        publishEvent(saved, previousStatus);
        return saved;
    }

    @Override
    @Transactional(readOnly = true)
    public String exportComplaintsCsv(AuthenticatedUser actor) {
        List<ComplaintTicket> all = ticketRepo.findAllByOrderByCreatedAtDesc();
        // Enforce branch isolation on CSV exports (fail-closed for COMPLAINT_STAFF; global for ADMIN)
        if (actor != null && "COMPLAINT_STAFF".equals(actor.role())) {
            String staffBranch = resolveStaffBranch(actor);
            if (staffBranch == null || staffBranch.isBlank()) {
                all = List.of();
            } else {
                String normalized = staffBranch.trim();
                all = all.stream()
                        .filter(t -> t.getBranch() != null && t.getBranch().trim().equalsIgnoreCase(normalized))
                        .toList();
            }
        }
        StringBuilder sb = new StringBuilder();
        sb.append("TicketCode,Title,Category,Priority,Status,CampusZone,Branch,Location,ReporterName,ReporterRole,ReporterEmail,AssignedTo,Description,ResolutionNotes,CreatedAt,ResolvedAt\n");
        for (ComplaintTicket t : all) {
            sb.append(csv(t.getTicketCode())).append(',')
              .append(csv(t.getTitle())).append(',')
              .append(csv(t.getCategory())).append(',')
              .append(csv(t.getPriority())).append(',')
              .append(csv(t.getStatus())).append(',')
              .append(csv(t.getCampusZone())).append(',')
              .append(csv(t.getBranch())).append(',')
              .append(csv(t.getLocation())).append(',')
              .append(csv(t.getReporterName())).append(',')
              .append(csv(t.getReporterRole())).append(',')
              .append(csv(t.getReporterEmail())).append(',')
              .append(csv(t.getAssignedStaffName())).append(',')
              .append(csv(t.getDescription())).append(',')
              .append(csv(t.getResolutionNotes())).append(',')
              .append(csv(t.getCreatedAt() != null ? t.getCreatedAt().toString() : "")).append(',')
              .append(csv(t.getResolvedAt() != null ? t.getResolvedAt().toString() : ""))
              .append('\n');
        }
        return sb.toString();
    }

    @Override
    public List<String> availableAssignmentStrategies() {
        return assignmentRouter.availableStrategies();
    }

    private Optional<UserAccount> selectTechnician(ComplaintTicket ticket, String strategyKey) {
        List<UserAccount> allTechnicians = userRepo.findByRole(Role.COMPLAINT_STAFF);
        if (allTechnicians.isEmpty()) return Optional.empty();
        List<UserAccount> technicians = allTechnicians;
        if (ticket.getBranch() != null && !ticket.getBranch().isBlank()) {
            String ticketBranch = ticket.getBranch().trim();
            List<UserAccount> branchMatches = allTechnicians.stream()
                    .filter(t -> t.getBranch() != null && t.getBranch().trim().equalsIgnoreCase(ticketBranch))
                    .toList();
            if (!branchMatches.isEmpty()) {
                technicians = branchMatches;
            }
        }
        Map<Long, Long> workloadMap = new HashMap<>();
        for (UserAccount tech : technicians) {
            workloadMap.put(tech.getId(), ticketRepo.countByTechnicianIdAndStatusNot(tech.getId(), "RESOLVED"));
        }
        return assignmentRouter.route(strategyKey, ticket, technicians, workloadMap);
    }

    private void enforceStaffBranchAccess(AuthenticatedUser actor, ComplaintTicket ticket) {
        if (actor != null && "COMPLAINT_STAFF".equals(actor.role())) {
            String staffBranch = resolveStaffBranch(actor);
            if (staffBranch == null || staffBranch.isBlank()
                    || ticket.getBranch() == null
                    || !ticket.getBranch().trim().equalsIgnoreCase(staffBranch.trim())) {
                throw new org.springframework.security.access.AccessDeniedException(
                        "Access denied: complaint " + ticket.getTicketCode() + " is outside your assigned branch.");
            }
        }
    }

    private void publishEvent(ComplaintTicket ticket, String previousStatus) {
        TicketLifecycleEvent event = new TicketLifecycleEvent(
                ticket.getTicketCode(),
                ticket.getTitle(),
                previousStatus,
                ticket.getStatus(),
                ticket.getReporterId(),
                ticket.getReporterName(),
                ticket.getAssignedStaffName(),
                ticket.getResolutionNotes(),
                Instant.now()
        );
        for (TicketLifecycleObserver observer : lifecycleObservers) {
            observer.onTicketEvent(event);
        }
    }

    private List<ComplaintTicket> applyFilters(List<ComplaintTicket> tickets, String status, String priority, String category, String search) {
        return tickets.stream()
                .filter(t -> status == null || status.isBlank() || "all".equalsIgnoreCase(status)
                        || ("all_active".equalsIgnoreCase(status) && !"RESOLVED".equalsIgnoreCase(t.getStatus()))
                        || t.getStatus().equalsIgnoreCase(status))
                .filter(t -> priority == null || priority.isBlank() || t.getPriority().equalsIgnoreCase(priority))
                .filter(t -> category == null || category.isBlank() || t.getCategory().toLowerCase(Locale.ROOT).contains(category.toLowerCase(Locale.ROOT)))
                .filter(t -> search == null || search.isBlank()
                        || t.getTicketCode().toLowerCase(Locale.ROOT).contains(search.toLowerCase(Locale.ROOT))
                        || t.getTitle().toLowerCase(Locale.ROOT).contains(search.toLowerCase(Locale.ROOT))
                        || t.getLocation().toLowerCase(Locale.ROOT).contains(search.toLowerCase(Locale.ROOT)))
                .toList();
    }

    private String csv(String v) {
        if (v == null) return "\"\"";
        String safe = v;
        if (!safe.isEmpty()) {
            char first = safe.charAt(0);
            if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
                safe = "'" + safe;
            }
        }
        return "\"" + safe.replace("\"", "\"\"") + "\"";
    }
}
