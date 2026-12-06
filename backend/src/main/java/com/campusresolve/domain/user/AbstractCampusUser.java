package com.campusresolve.domain.user;

import com.campusresolve.entity.Role;

/**
 * Abstract User base class (CO2 — Abstract Classes & Liskov Substitution Principle).
 * All concrete subtypes (StudentUser, TeacherUser, TechnicianUser, AdminUser) can be
 * substituted safely wherever AbstractCampusUser is expected.
 */
public abstract class AbstractCampusUser {

    private final Long id;
    private final String name;
    private final String rollNumber;
    private final String collegeEmail;
    private final String department;
    private final String branch;
    private final Role role;

    protected AbstractCampusUser(Long id, String name, String rollNumber,
                                 String collegeEmail, String department, String branch, Role role) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("User name cannot be blank.");
        }
        if (role == null) {
            throw new IllegalArgumentException("User role cannot be null.");
        }
        this.id = id;
        this.name = name.trim();
        this.rollNumber = rollNumber;
        this.collegeEmail = collegeEmail;
        this.department = department;
        this.branch = branch;
        this.role = role;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public String getRollNumber() { return rollNumber; }
    public String getCollegeEmail() { return collegeEmail; }
    public String getDepartment() { return department; }
    public String getBranch() { return branch; }
    public Role getRole() { return role; }

    public abstract String getDashboardRoute();
    public abstract boolean canSelfRegister();
    public abstract boolean canSubmitComplaints();
    public abstract boolean canResolveComplaints();
    public abstract boolean canViewAllCampusComplaints();
    public abstract String getRoleDisplayName();
}
