package com.campusresolve.entity;

import com.campusresolve.security.AesGcmAttributeConverter;
import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "complaint_tickets")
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

    @Convert(converter = AesGcmAttributeConverter.class)
    @Column(nullable = false, length = 4000)
    private String description;

    @Column(nullable = false)
    private String category;

    @Column(nullable = false)
    private String priority; // EMERGENCY, HIGH, MEDIUM, LOW

    @Column(nullable = false)
    private String status = "ASSIGNED"; // ASSIGNED, IN_PROGRESS, RESOLVED, ESCALATED

    private Long reporterId;
    private String reporterName;
    private String reporterEmail;
    private String reporterRole;
    @Convert(converter = AesGcmAttributeConverter.class)
    @Column(length = 1024)
    private String reporterContact;

    private String assignedStaffId = "STAFF-ENCRYPTED";
    private String assignedStaffName = "Complaint Management Staff";

    @Convert(converter = AesGcmAttributeConverter.class)
    @Column(length = 4000)
    private String resolutionNotes;

    @Column(length = 2000)
    private String aiSuggestedSteps;

    @Convert(converter = AesGcmAttributeConverter.class)
    @Column(length = 8000)
    private String attachmentsJson;

    @Convert(converter = AesGcmAttributeConverter.class)
    @Column(length = 8000)
    private String resolutionProofJson;

    private String slaRemaining;

    @Column(nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    private Instant updatedAt = Instant.now();
    private Instant resolvedAt;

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

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }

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

    public String getAssignedStaffId() { return assignedStaffId; }
    public void setAssignedStaffId(String assignedStaffId) { this.assignedStaffId = assignedStaffId; }

    public String getAssignedStaffName() { return assignedStaffName; }
    public void setAssignedStaffName(String assignedStaffName) { this.assignedStaffName = assignedStaffName; }

    public String getResolutionNotes() { return resolutionNotes; }
    public void setResolutionNotes(String resolutionNotes) { this.resolutionNotes = resolutionNotes; }

    public String getAiSuggestedSteps() { return aiSuggestedSteps; }
    public void setAiSuggestedSteps(String aiSuggestedSteps) { this.aiSuggestedSteps = aiSuggestedSteps; }

    public String getAttachmentsJson() { return attachmentsJson; }
    public void setAttachmentsJson(String attachmentsJson) { this.attachmentsJson = attachmentsJson; }

    public String getResolutionProofJson() { return resolutionProofJson; }
    public void setResolutionProofJson(String resolutionProofJson) { this.resolutionProofJson = resolutionProofJson; }

    public String getSlaRemaining() { return slaRemaining; }
    public void setSlaRemaining(String slaRemaining) { this.slaRemaining = slaRemaining; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }

    public Instant getResolvedAt() { return resolvedAt; }
    public void setResolvedAt(Instant resolvedAt) { this.resolvedAt = resolvedAt; }
}
