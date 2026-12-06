package com.campusresolve.entity;

import com.campusresolve.domain.user.AbstractCampusUser;
import com.campusresolve.domain.user.CampusUserFactory;
import com.campusresolve.security.AesGcmAttributeConverter;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;

@Entity
@Table(
    name = "user_accounts",
    uniqueConstraints = {
        @UniqueConstraint(name = "uk_user_roll_role", columnNames = {"rollNumber", "role"}),
        @UniqueConstraint(name = "uk_user_email_role", columnNames = {"collegeEmail", "role"})
    }
)
@JsonIgnoreProperties(ignoreUnknown = true)
public class UserAccount extends BaseUser {

    private String branch;

    private String department;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Role role;

    @Convert(converter = AesGcmAttributeConverter.class)
    @Column(length = 512)
    private String mfaSecret;

    @Column(nullable = false)
    private boolean mfaEnabled = false;

    public String getBranch() { return branch; }
    public void setBranch(String branch) { this.branch = branch; }

    public String getDepartment() { return department; }
    public void setDepartment(String department) { this.department = department; }

    public Role getRole() { return role; }
    public void setRole(Role role) { this.role = role; }

    public String getMfaSecret() { return mfaSecret; }
    public void setMfaSecret(String mfaSecret) { this.mfaSecret = mfaSecret; }

    public boolean isMfaEnabled() { return mfaEnabled; }
    public void setMfaEnabled(boolean mfaEnabled) { this.mfaEnabled = mfaEnabled; }

    public AbstractCampusUser toDomainUser() {
        return CampusUserFactory.fromEntity(this);
    }
}
