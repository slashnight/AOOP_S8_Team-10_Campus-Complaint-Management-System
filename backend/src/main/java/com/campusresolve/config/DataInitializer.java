package com.campusresolve.config;

import com.campusresolve.entity.AdminPhysicalToken;
import com.campusresolve.entity.Role;
import com.campusresolve.entity.UserAccount;
import com.campusresolve.repository.AdminPhysicalTokenRepository;
import com.campusresolve.repository.UserAccountRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
public class DataInitializer implements CommandLineRunner {

    private final UserAccountRepository userRepo;
    private final AdminPhysicalTokenRepository tokenRepo;
    private final PasswordEncoder passwordEncoder;
    private final JdbcTemplate jdbcTemplate;

    private final String encryptedStaffId;
    private final String encryptedStaffEmail;
    private final String staffPasswordBcryptHash;

    public DataInitializer(
            UserAccountRepository userRepo,
            AdminPhysicalTokenRepository tokenRepo,
            PasswordEncoder passwordEncoder,
            JdbcTemplate jdbcTemplate,
            @Value("${app.complaint.staff.id-enc}") String encryptedStaffId,
            @Value("${app.complaint.staff.email-enc}") String encryptedStaffEmail,
            @Value("${app.complaint.staff.password-hash}") String staffPasswordBcryptHash) {
        this.userRepo = userRepo;
        this.tokenRepo = tokenRepo;
        this.passwordEncoder = passwordEncoder;
        this.jdbcTemplate = jdbcTemplate;
        this.encryptedStaffId = encryptedStaffId;
        this.encryptedStaffEmail = encryptedStaffEmail;
        this.staffPasswordBcryptHash = staffPasswordBcryptHash;
    }

    @Override
    public void run(String... args) {
        migrateLegacyRollNumberConstraint();
        seedEncryptedComplaintStaff();
        seedAdminPhysicalTokens();
        cleanupLegacyMockTickets();
    }

    private void cleanupLegacyMockTickets() {
        try {
            jdbcTemplate.update("DELETE FROM COMPLAINT_TICKETS WHERE REPORTER_ID IS NULL");
        } catch (Exception ignored) {
        }
    }

    private void migrateLegacyRollNumberConstraint() {
        try {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                    SELECT tc.CONSTRAINT_NAME
                    FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS tc
                    JOIN INFORMATION_SCHEMA.KEY_COLUMN_USAGE kcu
                      ON tc.CONSTRAINT_NAME = kcu.CONSTRAINT_NAME
                     AND tc.TABLE_SCHEMA = kcu.TABLE_SCHEMA
                    WHERE UPPER(tc.TABLE_NAME) = 'USER_ACCOUNTS'
                      AND tc.CONSTRAINT_TYPE = 'UNIQUE'
                    GROUP BY tc.CONSTRAINT_NAME
                    HAVING COUNT(*) = 1 AND MAX(UPPER(kcu.COLUMN_NAME)) = 'ROLL_NUMBER'
                    """);
            for (Map<String, Object> row : rows) {
                String constraintName = String.valueOf(row.get("CONSTRAINT_NAME"));
                jdbcTemplate.execute("ALTER TABLE USER_ACCOUNTS DROP CONSTRAINT IF EXISTS \"" + constraintName + "\"");
            }
        } catch (Exception ignored) {
        }
    }

    /**
     * Replaces any legacy plaintext COMPLAINT_STAFF records with a single AES-256-GCM + BCrypt-12
     * encrypted vault record so no plaintext Staff ID, Email, or Password exists in code or DB.
     */
    private void seedEncryptedComplaintStaff() {
        List<UserAccount> existingStaff = userRepo.findByRole(Role.COMPLAINT_STAFF);
        UserAccount vaultStaff = null;
        for (UserAccount acc : existingStaff) {
            if (vaultStaff == null) {
                vaultStaff = acc;
            } else {
                userRepo.delete(acc);
            }
        }
        userRepo.flush();

        if (vaultStaff == null) {
            vaultStaff = new UserAccount();
        }

        vaultStaff.setName("Complaint Management Staff");
        vaultStaff.setRollNumber(encryptedStaffId);
        vaultStaff.setBranch("Campus Operations");
        vaultStaff.setDepartment("Complaint Management Cell");
        vaultStaff.setCollegeEmail(encryptedStaffEmail);
        vaultStaff.setPhoneNumber("ENCRYPTED");
        vaultStaff.setPasswordHash(staffPasswordBcryptHash);
        vaultStaff.setRole(Role.COMPLAINT_STAFF);
        vaultStaff.setMfaEnabled(true);
        vaultStaff.setActive(true);
        userRepo.saveAndFlush(vaultStaff);
    }

    private void seedAdminPhysicalTokens() {
        if (tokenRepo.findByTokenSerialIgnoreCaseAndActiveTrue("CR-HW-TOKEN-2026-001").isEmpty()) {
            AdminPhysicalToken token = new AdminPhysicalToken();
            token.setTokenSerial("CR-HW-TOKEN-2026-001");
            token.setTokenPassHash(passwordEncoder.encode("SOVEREIGN-KEY-9942-X9A7"));
            token.setAssignedAdminName("Sovereign Campus Admin");
            token.setAssignedAdminEmail("admin@campusresolve.edu");
            token.setHardwareLabel("YubiKey-5C NFC Hardware Pass #001");
            token.setActive(true);
            tokenRepo.save(token);
        }
    }
}
