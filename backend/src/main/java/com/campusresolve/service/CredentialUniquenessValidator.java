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
 * Enforces strict credential uniqueness across all non-Admin accounts
 * (STUDENT, TEACHER, and AES-256-GCM encrypted COMPLAINT_STAFF) in the encrypted database.
 * Ensures no two non-Admin users can ever share a Roll Number / ID, College Mail / Email, or Phone Number.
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
        if (targetRole == Role.ADMIN) {
            return;
        }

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

        List<UserAccount> allAccounts = userRepo.findAll();
        Map<String, String> conflicts = new LinkedHashMap<>();

        for (UserAccount existing : allAccounts) {
            if (existing.getRole() == Role.ADMIN) {
                continue;
            }
            if (excludeUserId != null && excludeUserId.equals(existing.getId())) {
                continue;
            }

            if (!trimmedRoll.isEmpty() && !conflicts.containsKey("rollNumber")) {
                String existingRoll = safeDecrypt(existing.getRollNumber());
                if (!existingRoll.isEmpty() && cryptoService.constantTimeEqualsIgnoreCase(trimmedRoll, existingRoll)) {
                    conflicts.put("rollNumber", rollLabel + " '" + trimmedRoll + "' is already in use.");
                }
            }

            if (!trimmedEmail.isEmpty() && !conflicts.containsKey("collegeEmail")) {
                String existingEmail = safeDecrypt(existing.getCollegeEmail());
                if (!existingEmail.isEmpty() && cryptoService.constantTimeEqualsIgnoreCase(trimmedEmail, existingEmail)) {
                    conflicts.put("collegeEmail", emailLabel + " '" + trimmedEmail + "' is already in use.");
                }
            }

            if (!normalizedCandidatePhone.isEmpty() && !conflicts.containsKey("phoneNumber")) {
                String rawExistingPhone = safeDecrypt(existing.getPhoneNumber());
                if (!rawExistingPhone.isEmpty() && !"ENCRYPTED".equalsIgnoreCase(rawExistingPhone)) {
                    String normalizedExistingPhone = normalizePhone(rawExistingPhone);
                    if (!normalizedExistingPhone.isEmpty()
                            && cryptoService.constantTimeEqualsIgnoreCase(normalizedCandidatePhone, normalizedExistingPhone)) {
                        conflicts.put("phoneNumber", "Phone Number '" + trimmedPhone + "' is already in use.");
                    }
                }
            }
        }

        if (!conflicts.isEmpty()) {
            String combinedMessage = String.join(" ", conflicts.values());
            throw new DuplicateCredentialException(combinedMessage, conflicts);
        }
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
