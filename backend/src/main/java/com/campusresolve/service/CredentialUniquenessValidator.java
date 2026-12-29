package com.campusresolve.service;

import com.campusresolve.entity.Role;
import com.campusresolve.entity.UserAccount;
import com.campusresolve.exception.DuplicateCredentialException;
import com.campusresolve.repository.UserAccountRepository;
import com.campusresolve.security.CredentialCryptoService;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Enforces strict per-role credential uniqueness across accounts in the encrypted database:
 * - STUDENT vs STUDENT: isolated (no two Students share Name, Roll No, College Mail, or Phone)
 * - TEACHER vs TEACHER: isolated (no two Teachers share Name, Faculty ID, College Mail, or Phone)
 * - COMPLAINT_STAFF vs COMPLAINT_STAFF: isolated (no two Staff share Name, Staff ID, Email, or Phone)
 * Cross-role databases remain completely independent so Student, Teacher, and Staff credentials do not collide.
 */
@Component
public class CredentialUniquenessValidator {

    private final UserAccountRepository userRepo;
    private final CredentialCryptoService cryptoService;

    public CredentialUniquenessValidator(
            UserAccountRepository userRepo,
            CredentialCryptoService cryptoService) {
        this.userRepo = userRepo;
        this.cryptoService = cryptoService;
    }

    public void validateForRole(
            Role targetRole,
            String candidateRollOrId,
            String candidateEmail,
            String candidatePhone,
            Long excludeUserId) {
        validateForRole(targetRole, null, candidateRollOrId, candidateEmail, candidatePhone, excludeUserId);
    }

    public void validateForRole(
            Role targetRole,
            String candidateName,
            String candidateRollOrId,
            String candidateEmail,
            String candidatePhone,
            Long excludeUserId) {
        if (targetRole == Role.ADMIN) {
            return;
        }

        String trimmedName = candidateName != null ? candidateName.trim() : "";
        String normalizedCandidateName = normalizeName(trimmedName);
        String trimmedRoll = candidateRollOrId != null ? candidateRollOrId.trim() : "";
        String trimmedEmail = candidateEmail != null ? candidateEmail.trim() : "";
        String trimmedPhone = candidatePhone != null ? candidatePhone.trim() : "";
        String normalizedCandidatePhone = normalizePhone(trimmedPhone);

        String rollLabel = switch (targetRole) {
            case STUDENT -> "Roll Number";
            case TEACHER -> "Faculty ID / Roll Number";
            case COMPLAINT_STAFF -> "Staff ID No";
            case ADMIN -> "ID";
        };
        String emailLabel = targetRole == Role.COMPLAINT_STAFF ? "Email" : "College Mail";

        String portalLabel = switch (targetRole) {
            case STUDENT -> "STUDENT";
            case TEACHER -> "TEACHER";
            case COMPLAINT_STAFF -> "COMPLAINT STAFF";
            case ADMIN -> "ADMIN";
        };

        List<UserAccount> allAccounts = userRepo.findByRole(targetRole);
        Map<String, String> conflicts = new LinkedHashMap<>();

        for (UserAccount existing : allAccounts) {
            if (existing.getRole() != targetRole) {
                continue;
            }
            if (excludeUserId != null && excludeUserId.equals(existing.getId())) {
                continue;
            }

            if (!normalizedCandidateName.isEmpty() && !conflicts.containsKey("name")) {
                String existingName = normalizeName(existing.getName());
                if (!existingName.isEmpty() && cryptoService.constantTimeEqualsIgnoreCase(normalizedCandidateName, existingName)) {
                    conflicts.put("name", "Full Name '" + trimmedName + "' is already in use in the " + portalLabel + " portal.");
                }
            }

            if (!trimmedRoll.isEmpty() && !conflicts.containsKey("rollNumber")) {
                String existingRoll = safeDecrypt(existing.getRollNumber());
                if (!existingRoll.isEmpty() && cryptoService.constantTimeEqualsIgnoreCase(trimmedRoll, existingRoll)) {
                    conflicts.put("rollNumber", rollLabel + " '" + trimmedRoll + "' is already in use in the " + portalLabel + " portal.");
                }
            }

            if (!trimmedEmail.isEmpty() && !conflicts.containsKey("collegeEmail")) {
                String existingEmail = safeDecrypt(existing.getCollegeEmail());
                if (!existingEmail.isEmpty() && cryptoService.constantTimeEqualsIgnoreCase(trimmedEmail, existingEmail)) {
                    conflicts.put("collegeEmail", emailLabel + " '" + trimmedEmail + "' is already in use in the " + portalLabel + " portal.");
                }
            }

            if (!normalizedCandidatePhone.isEmpty() && !conflicts.containsKey("phoneNumber")) {
                String rawExistingPhone = safeDecrypt(existing.getPhoneNumber());
                if (!rawExistingPhone.isEmpty() && !"ENCRYPTED".equalsIgnoreCase(rawExistingPhone)) {
                    String normalizedExistingPhone = normalizePhone(rawExistingPhone);
                    if (!normalizedExistingPhone.isEmpty()
                            && cryptoService.constantTimeEqualsIgnoreCase(normalizedCandidatePhone, normalizedExistingPhone)) {
                        conflicts.put("phoneNumber", "Phone Number '" + trimmedPhone + "' is already in use in the " + portalLabel + " portal.");
                    }
                }
            }
        }

        if (!conflicts.isEmpty()) {
            String combinedMessage = String.join(" ", conflicts.values());
            throw new DuplicateCredentialException(combinedMessage, conflicts);
        }
    }

    public static String normalizeName(String name) {
        if (name == null) return "";
        return name.trim().replaceAll("\\s+", " ");
    }

    public static String normalizePhone(String phone) {
        if (phone == null) return "";
        String cleaned = phone.trim().replaceAll("[\\s()\\-]", "");
        if ("ENCRYPTED".equalsIgnoreCase(cleaned)) return "";
        return cleaned;
    }

    private String safeDecrypt(String value) {
        if (value == null || value.isBlank()) return "";
        try {
            return cryptoService.decryptAtRest(value).trim();
        } catch (Exception e) {
            return value.trim();
        }
    }
}
