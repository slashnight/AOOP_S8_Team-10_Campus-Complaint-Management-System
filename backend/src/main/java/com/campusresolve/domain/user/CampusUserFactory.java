package com.campusresolve.domain.user;

import com.campusresolve.entity.UserAccount;

/**
 * Maps persisted UserAccount entities to polymorphic AbstractCampusUser subtypes (CO2 — LSP).
 */
public final class CampusUserFactory {
    private CampusUserFactory() {}

    public static AbstractCampusUser fromEntity(UserAccount u) {
        return switch (u.getRole()) {
            case STUDENT -> new StudentUser(u.getId(), u.getName(), u.getRollNumber(), u.getCollegeEmail(), u.getDepartment(), u.getBranch());
            case TEACHER -> new TeacherUser(u.getId(), u.getName(), u.getRollNumber(), u.getCollegeEmail(), u.getDepartment(), u.getBranch());
            case COMPLAINT_STAFF -> new TechnicianUser(u.getId(), u.getName(), "STAFF-ENCRYPTED", "encrypted@campusresolve.local", u.getDepartment(), u.getBranch());
            case ADMIN -> new AdminUser(u.getId(), u.getName(), u.getRollNumber(), u.getCollegeEmail(), u.getDepartment(), u.getBranch());
        };
    }
}
