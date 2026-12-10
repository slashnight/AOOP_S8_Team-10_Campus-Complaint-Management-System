package com.campusresolve.entity;

import com.campusresolve.domain.model.ComplaintCategory;
import com.campusresolve.domain.model.ResolutionRecord;
import com.campusresolve.domain.state.TicketState;
import com.campusresolve.domain.state.TicketStateFactory;
import com.campusresolve.security.AesGcmAttributeConverter;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.*;

import java.time.Instant;

/**
 * Encapsulated Complaint entity (CO1, CO3, CO5):
 * - Protects status & resolution invariants through the TicketState state machine.
 * - Maps a JPA foreign key (`complaint_tickets.technician_id` -> `user_accounts.id`).
 * - Embeds `ResolutionRecord` with AES-256-GCM encrypted notes & proof media.
 */
@Entity
@Table(name = "complaint_tickets")
@JsonIgnoreProperties(ignoreUnknown = true)
public class ComplaintTicket {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String ticketCode;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false)
    private String location;

    private String campusZone = "NORTH";

    private String branch;

    @Convert(converter = AesGcmAttributeConverter.class)
    @Column(nullable = false, length = 4000)
    private String description;

    @Column(nullable = false)
    private String category;

    @Column(nullable = false)
    private String priority; // EMERGENCY, HIGH, MEDIUM, LOW

    @Column(nullable = false)
    private String status = "REGISTERED"; // REGISTERED -> ASSIGNED <-> IN_PROGRESS -> RESOLVED

    private Long reporterId;
    private String reporterName;
    private String reporterEmail;
    private String reporterRole;

    @Convert(converter = AesGcmAttributeConverter.class)
    @Column(length = 1024)
    private String reporterContact;

    /**
     * Relational ORM foreign-key mapping (`complaint_tickets.technician_id` -> `user_accounts.id`) (CO5).
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "technician_id")
    @JsonIgnore
    private UserAccount technician;

    private String assignedStaffId = "STAFF-ENCRYPTED";
    private String assignedStaffName = "Complaint Management Staff";

    @Embedded
    @JsonIgnore
    private ResolutionRecord resolution;

    @Column(length = 2000)
    private String aiSuggestedSteps;

    @Convert(converter = AesGcmAttributeConverter.class)
    @Column(length = 8000)
    private String attachmentsJson;

    private String slaRemaining;

    private Boolean reporterNotificationSeen = false;
    private Instant reporterSeenAt;

    @Column(nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    private Instant updatedAt = Instant.now();

    // --- State Machine Domain Operations (CO1, CO3) ---

    @JsonIgnore
    public TicketState currentState() {
        return TicketStateFactory.forStatus(this.status);
    }

    public void assignTo(UserAccount targetTechnician) {
        currentState().assign(this, targetTechnician);
    }

    public void startProgress(UserAccount actorTechnician) {
        currentState().startProgress(this, actorTechnician);
    }

    public void resolveWith(ResolutionRecord verifiedResolution, UserAccount actorTechnician) {
        currentState().resolve(this, verifiedResolution, actorTechnician);
    }

    public void applyTechnicianAssignment(UserAccount tech) {
        if (tech != null) {
            this.technician = tech;
            this.assignedStaffId = tech.getRole() == Role.COMPLAINT_STAFF ? "STAFF-ENCRYPTED" : tech.getRollNumber();
            this.assignedStaffName = tech.getName();
        }
    }

    public void applyVerifiedResolution(ResolutionRecord verifiedResolution) {
        this.resolution = verifiedResolution;
        this.slaRemaining = "Completed";
    }

    public void transitionStatusInternal(String nextStatus) {
        this.status = nextStatus;
        this.updatedAt = Instant.now();
    }

    public void markReporterNotificationSeen() {
        this.reporterNotificationSeen = true;
        this.reporterSeenAt = Instant.now();
    }

    // --- Encapsulated Getters & Setters ---

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getTicketCode() { return ticketCode; }
    public void setTicketCode(String ticketCode) { this.ticketCode = ticketCode; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getLocation() { return location; }
    public void setLocation(String location) { this.location = location; }

    public String getCampusZone() { return campusZone; }
    public void setCampusZone(String campusZone) { this.campusZone = campusZone; }

    public String getBranch() { return branch; }
    public void setBranch(String branch) { this.branch = branch; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public String getCategory() { return category; }
    public void setCategory(String category) {
        this.category = ComplaintCategory.fromLabel(category).getDisplayName();
    }

    public String getPriority() { return priority; }
    public void setPriority(String priority) { this.priority = priority; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public Long getReporterId() { return reporterId; }
    public void setReporterId(Long reporterId) { this.reporterId = reporterId; }

    public String getReporterName() { return reporterName; }
    public void setReporterName(String reporterName) { this.reporterName = reporterName; }

    public String getReporterEmail() { return reporterEmail; }
    public void setReporterEmail(String reporterEmail) { this.reporterEmail = reporterEmail; }

    public String getReporterRole() { return reporterRole; }
    public void setReporterRole(String reporterRole) { this.reporterRole = reporterRole; }

    public String getReporterContact() { return reporterContact; }
    public void setReporterContact(String reporterContact) { this.reporterContact = reporterContact; }

    public UserAccount getTechnician() { return technician; }
    public void setTechnician(UserAccount technician) { this.technician = technician; }

    @JsonProperty("technicianId")
    public Long getTechnicianId() {
        return technician != null ? technician.getId() : null;
    }

    public String getAssignedStaffId() { return assignedStaffId; }
    public void setAssignedStaffId(String assignedStaffId) { this.assignedStaffId = assignedStaffId; }

    public String getAssignedStaffName() { return assignedStaffName; }
    public void setAssignedStaffName(String assignedStaffName) { this.assignedStaffName = assignedStaffName; }

    @JsonProperty("resolutionNotes")
    public String getResolutionNotes() {
        return resolution != null ? resolution.getResolutionNotes() : null;
    }

    @JsonProperty("resolutionNotes")
    public void setResolutionNotes(String notes) {
        if (notes != null) {
            this.resolution = ResolutionRecord.fromPersisted(
                    notes,
                    this.resolution != null ? this.resolution.getResolutionProofJson() : null,
                    this.resolution != null ? this.resolution.getResolvedAt() : null);
        }
    }

    @JsonProperty("resolutionProofJson")
    public String getResolutionProofJson() {
        return resolution != null ? resolution.getResolutionProofJson() : null;
    }

    @JsonProperty("resolutionProofJson")
    public void setResolutionProofJson(String proofJson) {
        if (proofJson != null) {
            this.resolution = ResolutionRecord.fromPersisted(
                    this.resolution != null ? this.resolution.getResolutionNotes() : null,
                    proofJson,
                    this.resolution != null ? this.resolution.getResolvedAt() : null);
        }
    }

    @JsonProperty("resolvedAt")
    public Instant getResolvedAt() {
        return resolution != null ? resolution.getResolvedAt() : null;
    }

    @JsonProperty("resolvedAt")
    public void setResolvedAt(Instant resolvedAt) {
        if (resolvedAt != null) {
            this.resolution = ResolutionRecord.fromPersisted(
                    this.resolution != null ? this.resolution.getResolutionNotes() : null,
                    this.resolution != null ? this.resolution.getResolutionProofJson() : null,
                    resolvedAt);
        }
    }

    public String getAiSuggestedSteps() { return aiSuggestedSteps; }
    public void setAiSuggestedSteps(String aiSuggestedSteps) { this.aiSuggestedSteps = aiSuggestedSteps; }

    public String getAttachmentsJson() { return attachmentsJson; }
    public void setAttachmentsJson(String attachmentsJson) { this.attachmentsJson = attachmentsJson; }

    public String getSlaRemaining() { return slaRemaining; }
    public void setSlaRemaining(String slaRemaining) { this.slaRemaining = slaRemaining; }

    public boolean isReporterNotificationSeen() {
        return Boolean.TRUE.equals(reporterNotificationSeen);
    }

    public void setReporterNotificationSeen(Boolean reporterNotificationSeen) {
        this.reporterNotificationSeen = Boolean.TRUE.equals(reporterNotificationSeen);
    }

    public Instant getReporterSeenAt() { return reporterSeenAt; }
    public void setReporterSeenAt(Instant reporterSeenAt) { this.reporterSeenAt = reporterSeenAt; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
