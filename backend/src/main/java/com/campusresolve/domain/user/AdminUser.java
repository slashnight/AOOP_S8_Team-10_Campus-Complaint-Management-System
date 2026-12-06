package com.campusresolve.domain.user;

import com.campusresolve.entity.Role;

public final class AdminUser extends AbstractCampusUser {
    public AdminUser(Long id, String name, String rollNumber, String collegeEmail, String department, String branch) {
        super(id, name, rollNumber, collegeEmail, department, branch, Role.ADMIN);
    }

    @Override public String getDashboardRoute() { return "/Admin/Admin-Dashboard.html"; }
    @Override public boolean canSelfRegister() { return false; }
    @Override public boolean canSubmitComplaints() { return false; }
    @Override public boolean canResolveComplaints() { return true; }
    @Override public boolean canViewAllCampusComplaints() { return true; }
    @Override public String getRoleDisplayName() { return "Sovereign Campus Admin"; }
}
