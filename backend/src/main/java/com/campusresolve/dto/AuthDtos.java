package com.campusresolve.dto;

import com.campusresolve.entity.Role;
import com.campusresolve.entity.UserAccount;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public final class AuthDtos {

    private AuthDtos() {}

    public record RegisterRequest(
            @NotBlank(message = "Name is required") String name,
            @NotBlank(message = "Roll number / ID is required") String rollNumber,
            @NotBlank(message = "Branch is required") String branch,
            @NotBlank(message = "Department is required") String department,
            @NotBlank(message = "College email is required") @Email(message = "Valid college email required") String collegeEmail,
            @NotBlank(message = "Phone number is required") String phoneNumber,
            @NotBlank(message = "Password is required") String password,
            @NotBlank(message = "Confirm password is required") String confirmPassword,
            @NotBlank(message = "Role is required") String role
    ) {}

    public record StudentTeacherLoginRequest(
            @NotBlank(message = "Email or Roll Number is required") String identifier,
            @NotBlank(message = "Password is required") String password,
            @NotBlank(message = "Role is required") String role
    ) {}

    public record MfaVerifyRequest(
            @NotBlank(message = "Pending MFA token is required") String pendingToken,
            @NotBlank(message = "6-digit MFA code is required") String code
    ) {}

    public record ComplaintStaffLoginRequest(
            String encryptedPayload,
            String idNo,
            String email,
            String password,
            String branch
    ) {}

    public record AdminTokenLoginRequest(
            String encryptedPayload,
            String tokenSerial,
            String tokenPasskey
    ) {}

    public record MfaChallengeResponse(
            boolean mfaRequired,
            boolean enrollmentRequired,
            String pendingToken,
            String qrCodeDataUrl,
            String manualSecret,
            String otpauthUri,
            String message
    ) {}

    public record UserSummary(
            Long id,
            String name,
            String rollNumber,
            String branch,
            String department,
            String collegeEmail,
            String phoneNumber,
            String role,
            boolean mfaEnabled
    ) {
        public static UserSummary fromEntity(UserAccount u) {
            boolean isStaff = u.getRole() == Role.COMPLAINT_STAFF;
            return new UserSummary(
                    u.getId(),
                    u.getName(),
                    isStaff ? "STAFF-ENCRYPTED" : u.getRollNumber(),
                    u.getBranch(),
                    u.getDepartment(),
                    isStaff ? "encrypted@campusresolve.local" : u.getCollegeEmail(),
                    isStaff ? "ENCRYPTED" : u.getPhoneNumber(),
                    u.getRole().name(),
                    u.isMfaEnabled()
            );
        }
    }

    public record AuthSuccessResponse(
            String accessToken,
            UserSummary user,
            String message
    ) {}
}
