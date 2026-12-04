package com.campusresolve.controller;

import com.campusresolve.entity.ComplaintTicket;
import com.campusresolve.entity.UserAccount;
import com.campusresolve.repository.ComplaintTicketRepository;
import com.campusresolve.repository.UserAccountRepository;
import com.campusresolve.security.EncryptedDataVaultService;
import com.campusresolve.security.JwtAuthenticationFilter.AuthenticatedUser;
import com.campusresolve.service.ComplaintClassifierService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

@RestController
@RequestMapping("/api/complaints")
public class ComplaintController {

    private final ComplaintTicketRepository ticketRepo;
    private final UserAccountRepository userRepo;
    private final ComplaintClassifierService classifierService;
    private final EncryptedDataVaultService vaultService;
    private final ObjectMapper objectMapper;

    public ComplaintController(ComplaintTicketRepository ticketRepo,
                               UserAccountRepository userRepo,
                               ComplaintClassifierService classifierService,
                               EncryptedDataVaultService vaultService,
                               ObjectMapper objectMapper) {
        this.ticketRepo = ticketRepo;
        this.userRepo = userRepo;
        this.classifierService = classifierService;
        this.vaultService = vaultService;
        this.objectMapper = objectMapper;
    }

    public record ClassifyRequest(String title, String description, String location) {}

    public record CreateComplaintRequest(
            @NotBlank(message = "Title is required") String title,
            @NotBlank(message = "Location is required") String location,
            @NotBlank(message = "Description is required") String description,
            String campusZone,
            String category,
            String priority,
            String attachmentsJson
    ) {}

    public record UpdateStatusRequest(
            @NotBlank(message = "Status is required") String status,
            String resolutionNotes,
            String resolutionProofJson,
            String assignedStaffId,
            String assignedStaffName
    ) {}

    @PostMapping("/classify")
    public ResponseEntity<?> classifyPreview(@RequestBody ClassifyRequest req) {
        var result = classifierService.classify(req.title(), req.description(), req.location());
        return ResponseEntity.ok(result);
    }

    @GetMapping
    public ResponseEntity<List<ComplaintTicket>> listComplaints(
            @AuthenticationPrincipal AuthenticatedUser auth,
            @RequestParam(required = false) String campusZone,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String priority,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String search,
            @RequestParam(required = false, defaultValue = "false") boolean mineOnly) {

        List<ComplaintTicket> tickets;
        if (mineOnly || "STUDENT".equals(auth.role()) || "TEACHER".equals(auth.role())) {
            tickets = ticketRepo.findByReporterIdOrderByCreatedAtDesc(auth.userId());
        } else if (campusZone != null && !campusZone.isBlank() && !"ALL".equalsIgnoreCase(campusZone)) {
            tickets = ticketRepo.findByCampusZoneOrderByCreatedAtDesc(campusZone.toUpperCase());
        } else {
            tickets = ticketRepo.findAllByOrderByCreatedAtDesc();
        }

        List<ComplaintTicket> filtered = tickets.stream()
                .filter(t -> status == null || status.isBlank() || "all".equalsIgnoreCase(status)
                        || ("all_active".equalsIgnoreCase(status) && !"RESOLVED".equalsIgnoreCase(t.getStatus()))
                        || t.getStatus().equalsIgnoreCase(status))
                .filter(t -> priority == null || priority.isBlank() || t.getPriority().equalsIgnoreCase(priority))
                .filter(t -> category == null || category.isBlank() || t.getCategory().toLowerCase().contains(category.toLowerCase()))
                .filter(t -> search == null || search.isBlank()
                        || t.getTicketCode().toLowerCase().contains(search.toLowerCase())
                        || t.getTitle().toLowerCase().contains(search.toLowerCase())
                        || t.getLocation().toLowerCase().contains(search.toLowerCase()))
                .toList();

        return ResponseEntity.ok(filtered);
    }

    @PostMapping
    public ResponseEntity<?> createComplaint(@AuthenticationPrincipal AuthenticatedUser auth,
                                             @Valid @RequestBody CreateComplaintRequest req) {
        UserAccount reporter = userRepo.findById(auth.userId()).orElse(null);
        var classified = classifierService.classify(req.title(), req.description(), req.location());

        ComplaintTicket ticket = new ComplaintTicket();
        ticket.setTicketCode("TICK-" + ThreadLocalRandom.current().nextInt(8100, 9999));
        ticket.setTitle(req.title().trim());
        ticket.setLocation(req.location().trim());
        ticket.setCampusZone(req.campusZone() != null && !req.campusZone().isBlank()
                ? req.campusZone().trim().toUpperCase() : "NORTH");
        ticket.setDescription(req.description().trim());
        ticket.setCategory(req.category() != null && !req.category().isBlank()
                ? req.category().trim() : classified.category());
        ticket.setPriority(req.priority() != null && !req.priority().isBlank()
                ? req.priority().trim().toUpperCase() : classified.priority());
        ticket.setStatus("ASSIGNED");
        ticket.setSlaRemaining(classified.slaRemaining());
        ticket.setAttachmentsJson(req.attachmentsJson());

        try {
            ticket.setAiSuggestedSteps(objectMapper.writeValueAsString(classified.suggestedSteps()));
        } catch (JsonProcessingException e) {
            ticket.setAiSuggestedSteps("[]");
        }

        if (reporter != null) {
            ticket.setReporterId(reporter.getId());
            ticket.setReporterName(reporter.getName());
            ticket.setReporterEmail(reporter.getCollegeEmail());
            ticket.setReporterRole(reporter.getRole().name() + " • " + reporter.getDepartment() + " (" + reporter.getRollNumber() + ")");
            ticket.setReporterContact((reporter.getPhoneNumber() != null ? reporter.getPhoneNumber() : "") + " • " + reporter.getCollegeEmail());
        } else {
            ticket.setReporterId(auth.userId());
            ticket.setReporterName(auth.email());
            ticket.setReporterEmail(auth.email());
            ticket.setReporterRole(auth.role());
        }

        ComplaintTicket saved = ticketRepo.saveAndFlush(ticket);
        vaultService.syncToEncryptedFile();
        return ResponseEntity.ok(saved);
    }

    @PatchMapping("/{ticketCode}/status")
    public ResponseEntity<?> updateStatus(@PathVariable String ticketCode,
                                          @Valid @RequestBody UpdateStatusRequest req) {
        return ticketRepo.findByTicketCode(ticketCode)
                .map(ticket -> {
                    String nextStatus = req.status().trim().toUpperCase();
                    if ("RESOLVED".equals(nextStatus)) {
                        if (req.resolutionNotes() == null || req.resolutionNotes().isBlank()) {
                            return ResponseEntity.badRequest().body(Map.of(
                                    "error", "Diagnostic summary / resolution notes are mandatory before completing this ticket."
                            ));
                        }
                        if (!hasValidProofMedia(req.resolutionProofJson())) {
                            return ResponseEntity.badRequest().body(Map.of(
                                    "error", "Uploading at least one completion photo or video proof is mandatory before completing this ticket."
                            ));
                        }
                        ticket.setResolutionProofJson(req.resolutionProofJson().trim());
                        ticket.setResolvedAt(Instant.now());
                        ticket.setSlaRemaining("Completed");
                    }
                    ticket.setStatus(nextStatus);
                    ticket.setUpdatedAt(Instant.now());
                    if (req.resolutionNotes() != null && !req.resolutionNotes().isBlank()) {
                        ticket.setResolutionNotes(req.resolutionNotes().trim());
                    }
                    if (req.assignedStaffId() != null && !req.assignedStaffId().isBlank()) {
                        ticket.setAssignedStaffId(req.assignedStaffId().trim());
                    }
                    if (req.assignedStaffName() != null && !req.assignedStaffName().isBlank()) {
                        ticket.setAssignedStaffName(req.assignedStaffName().trim());
                    }
                    ComplaintTicket updated = ticketRepo.saveAndFlush(ticket);
                    vaultService.syncToEncryptedFile();
                    return ResponseEntity.ok((Object) updated);
                })
                .orElse(ResponseEntity.notFound().build());
    }

    private boolean hasValidProofMedia(String proofJson) {
        if (proofJson == null || proofJson.isBlank()) return false;
        try {
            var node = objectMapper.readTree(proofJson);
            return node.isArray() && !node.isEmpty();
        } catch (Exception e) {
            return false;
        }
    }

    @GetMapping("/export/csv")
    public ResponseEntity<String> exportCsv() {
        List<ComplaintTicket> all = ticketRepo.findAllByOrderByCreatedAtDesc();
        StringBuilder sb = new StringBuilder();
        sb.append("TicketCode,Title,Category,Priority,Status,CampusZone,Location,Reporter,AssignedTo,CreatedAt\n");
        for (ComplaintTicket t : all) {
            sb.append(csv(t.getTicketCode())).append(',')
              .append(csv(t.getTitle())).append(',')
              .append(csv(t.getCategory())).append(',')
              .append(csv(t.getPriority())).append(',')
              .append(csv(t.getStatus())).append(',')
              .append(csv(t.getCampusZone())).append(',')
              .append(csv(t.getLocation())).append(',')
              .append(csv(t.getReporterName())).append(',')
              .append(csv(t.getAssignedStaffName())).append(',')
              .append(csv(t.getCreatedAt() != null ? t.getCreatedAt().toString() : ""))
              .append('\n');
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=campusresolve-complaints.csv")
                .contentType(MediaType.parseMediaType("text/csv"))
                .body(sb.toString());
    }

    private String csv(String v) {
        if (v == null) return "\"\"";
        return "\"" + v.replace("\"", "\"\"") + "\"";
    }
}
