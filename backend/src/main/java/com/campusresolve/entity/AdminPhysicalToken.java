package com.campusresolve.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "admin_physical_tokens")
public class AdminPhysicalToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String tokenSerial;

    @Column(nullable = false)
    private String tokenPassHash;

    @Column(nullable = false)
    private String assignedAdminName;

    @Column(nullable = false)
    private String assignedAdminEmail;

    private String hardwareLabel;

    @Column(nullable = false)
    private boolean active = true;

    private Instant lastUsedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getTokenSerial() { return tokenSerial; }
    public void setTokenSerial(String tokenSerial) { this.tokenSerial = tokenSerial; }

    public String getTokenPassHash() { return tokenPassHash; }
    public void setTokenPassHash(String tokenPassHash) { this.tokenPassHash = tokenPassHash; }

    public String getAssignedAdminName() { return assignedAdminName; }
    public void setAssignedAdminName(String assignedAdminName) { this.assignedAdminName = assignedAdminName; }

    public String getAssignedAdminEmail() { return assignedAdminEmail; }
    public void setAssignedAdminEmail(String assignedAdminEmail) { this.assignedAdminEmail = assignedAdminEmail; }

    public String getHardwareLabel() { return hardwareLabel; }
    public void setHardwareLabel(String hardwareLabel) { this.hardwareLabel = hardwareLabel; }

    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }

    public Instant getLastUsedAt() { return lastUsedAt; }
    public void setLastUsedAt(Instant lastUsedAt) { this.lastUsedAt = lastUsedAt; }
}
