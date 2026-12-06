package com.campusresolve.domain.user;

import com.campusresolve.entity.Role;

public final class TechnicianUser extends AbstractCampusUser {
    public TechnicianUser(Long id, String name, String rollNumber, String collegeEmail, String department, String branch) {
        super(id, name, rollNumber, collegeEmail, department, branch, Role.COMPLAINT_STAFF);
    }

    @Override public String getDashboardRoute() { return "/Complaint/Complaint-Dashboard.html"; }
    @Override public boolean canSelfRegister() { return false; }
    @Override public boolean canSubmitComplaints() { return false; }
    @Override public boolean canResolveComplaints() { return true; }
    @Override public boolean canViewAllCampusComplaints() { return true; }
    @Override public String getRoleDisplayName() { return "Complaint Staff / Technician"; }
}
