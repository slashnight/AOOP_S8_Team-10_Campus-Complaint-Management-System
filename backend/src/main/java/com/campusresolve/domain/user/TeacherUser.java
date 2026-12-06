package com.campusresolve.domain.user;

import com.campusresolve.entity.Role;

public final class TeacherUser extends AbstractCampusUser {
    public TeacherUser(Long id, String name, String rollNumber, String collegeEmail, String department, String branch) {
        super(id, name, rollNumber, collegeEmail, department, branch, Role.TEACHER);
    }

    @Override public String getDashboardRoute() { return "/Teachers/Teachers-Dashboard.html"; }
    @Override public boolean canSelfRegister() { return true; }
    @Override public boolean canSubmitComplaints() { return true; }
    @Override public boolean canResolveComplaints() { return false; }
    @Override public boolean canViewAllCampusComplaints() { return false; }
    @Override public String getRoleDisplayName() { return "Teacher / Faculty"; }
}
