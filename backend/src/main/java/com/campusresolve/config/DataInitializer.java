package com.campusresolve.config;

import com.campusresolve.entity.AdminPhysicalToken;
import com.campusresolve.entity.ComplaintTicket;
import com.campusresolve.entity.Role;
import com.campusresolve.entity.UserAccount;
import com.campusresolve.repository.AdminPhysicalTokenRepository;
import com.campusresolve.repository.ComplaintTicketRepository;
import com.campusresolve.repository.UserAccountRepository;
import com.campusresolve.security.EncryptedDataVaultService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.List;
import java.util.Map;

@Component
public class DataInitializer implements CommandLineRunner {

    private final UserAccountRepository userRepo;
    private final AdminPhysicalTokenRepository tokenRepo;
    private final ComplaintTicketRepository ticketRepo;
    private final PasswordEncoder passwordEncoder;
    private final JdbcTemplate jdbcTemplate;
    private final EncryptedDataVaultService vaultService;

    private final String encryptedStaffId;
    private final String encryptedStaffEmail;
    private final String staffPasswordBcryptHash;
    private final String adminTokenPasskeyHash;
    private final boolean legacyMigrationEnabled;

    public DataInitializer(
            UserAccountRepository userRepo,
            AdminPhysicalTokenRepository tokenRepo,
            ComplaintTicketRepository ticketRepo,
            PasswordEncoder passwordEncoder,
            JdbcTemplate jdbcTemplate,
            EncryptedDataVaultService vaultService,
            @Value("${app.complaint.staff.id-enc}") String encryptedStaffId,
            @Value("${app.complaint.staff.email-enc}") String encryptedStaffEmail,
            @Value("${app.complaint.staff.password-hash}") String staffPasswordBcryptHash,
            @Value("${app.admin.token.passkey-hash}") String adminTokenPasskeyHash,
            @Value("${app.vault.migrate-legacy:true}") boolean legacyMigrationEnabled) {
        this.userRepo = userRepo;
        this.tokenRepo = tokenRepo;
        this.ticketRepo = ticketRepo;
        this.passwordEncoder = passwordEncoder;
        this.jdbcTemplate = jdbcTemplate;
        this.vaultService = vaultService;
        this.encryptedStaffId = encryptedStaffId;
        this.encryptedStaffEmail = encryptedStaffEmail;
        this.staffPasswordBcryptHash = staffPasswordBcryptHash;
        this.adminTokenPasskeyHash = adminTokenPasskeyHash;
        this.legacyMigrationEnabled = legacyMigrationEnabled;
    }

    @Override
    public void run(String... args) {
        migrateLegacyRollNumberConstraint();
        vaultService.restoreFromEncryptedFileIfEmpty();
        if (legacyMigrationEnabled) {
            migrateAndRemoveLegacyPlaintextH2IfPresent();
        }
        seedEncryptedComplaintStaff();
        seedAdminPhysicalTokens();
        cleanupLegacyMockTickets();
        vaultService.syncToEncryptedFile();
    }

    /**
     * One-time automatic migration: imports existing Student/Teacher accounts and tickets from the
     * old unencrypted `campusresolve.mv.db` into the new `CIPHER=AES` encrypted database, then
     * deletes the old unencrypted `.mv.db`, `.lock.db`, and `.trace.db` files from disk.
     */
    private void migrateAndRemoveLegacyPlaintextH2IfPresent() {
        Path dataDir = (Files.isDirectory(Paths.get("backend"))
                ? Paths.get("backend/data")
                : Paths.get("data")).toAbsolutePath().normalize();
        Path legacyMv = dataDir.resolve("campusresolve.mv.db");
        Path legacyLock = dataDir.resolve("campusresolve.lock.db");
        Path legacyTrace = dataDir.resolve("campusresolve.trace.db");

        try {
            Files.deleteIfExists(legacyLock);
        } catch (Exception ignored) {
        }

        if (!Files.exists(legacyMv)) {
            try { Files.deleteIfExists(legacyTrace); } catch (Exception ignored) {}
            return;
        }

        String legacyBase = dataDir.resolve("campusresolve").toString().replace('\\', '/');
        String legacyJdbcUrl = "jdbc:h2:file:" + legacyBase + ";FILE_LOCK=FS";

        try (Connection conn = DriverManager.getConnection(legacyJdbcUrl, "sa", "");
             Statement st = conn.createStatement()) {

            try (ResultSet rs = st.executeQuery(
                    "SELECT NAME, ROLL_NUMBER, BRANCH, DEPARTMENT, COLLEGE_EMAIL, PHONE_NUMBER, PASSWORD_HASH, ROLE, MFA_SECRET, MFA_ENABLED, ACTIVE FROM USER_ACCOUNTS")) {
                while (rs.next()) {
                    String roleStr = rs.getString("ROLE");
                    if ("COMPLAINT_STAFF".equalsIgnoreCase(roleStr) || "ADMIN".equalsIgnoreCase(roleStr)) {
                        continue;
                    }
                    String email = rs.getString("COLLEGE_EMAIL");
                    Role parsedRole = Role.valueOf(roleStr.toUpperCase());
                    if (email != null && userRepo.findByCollegeEmailIgnoreCaseAndRole(email, parsedRole).isEmpty()) {
                        UserAccount u = new UserAccount();
                        u.setName(rs.getString("NAME"));
                        u.setRollNumber(rs.getString("ROLL_NUMBER"));
                        u.setBranch(rs.getString("BRANCH"));
                        u.setDepartment(rs.getString("DEPARTMENT"));
                        u.setCollegeEmail(email);
                        u.setPhoneNumber(rs.getString("PHONE_NUMBER"));
                        u.setPasswordHash(rs.getString("PASSWORD_HASH"));
                        u.setRole(Role.valueOf(roleStr.toUpperCase()));
                        u.setMfaSecret(rs.getString("MFA_SECRET"));
                        u.setMfaEnabled(rs.getBoolean("MFA_ENABLED"));
                        u.setActive(rs.getBoolean("ACTIVE"));
                        userRepo.saveAndFlush(u);
                    }
                }
            }

            try (ResultSet trs = st.executeQuery(
                    "SELECT TICKET_CODE, TITLE, LOCATION, CAMPUS_ZONE, DESCRIPTION, CATEGORY, PRIORITY, STATUS, REPORTER_NAME, REPORTER_EMAIL, REPORTER_ROLE, REPORTER_CONTACT, ASSIGNED_STAFF_ID, ASSIGNED_STAFF_NAME, RESOLUTION_NOTES, AI_SUGGESTED_STEPS, ATTACHMENTS_JSON, RESOLUTION_PROOF_JSON, SLA_REMAINING, CREATED_AT, UPDATED_AT, RESOLVED_AT FROM COMPLAINT_TICKETS WHERE REPORTER_ID IS NOT NULL")) {
                while (trs.next()) {
                    String code = trs.getString("TICKET_CODE");
                    if (code != null && ticketRepo.findByTicketCode(code).isEmpty()) {
                        ComplaintTicket t = new ComplaintTicket();
                        t.setTicketCode(code);
                        t.setTitle(trs.getString("TITLE"));
                        t.setLocation(trs.getString("LOCATION"));
                        t.setCampusZone(trs.getString("CAMPUS_ZONE"));
                        t.setDescription(trs.getString("DESCRIPTION"));
                        t.setCategory(trs.getString("CATEGORY"));
                        t.setPriority(trs.getString("PRIORITY"));
                        t.setStatus(trs.getString("STATUS"));
                        t.setReporterName(trs.getString("REPORTER_NAME"));
                        String repEmail = trs.getString("REPORTER_EMAIL");
                        t.setReporterEmail(repEmail);
                        if (repEmail != null) {
                            String repRoleStr = trs.getString("REPORTER_ROLE");
                            Role inferredRole = (repRoleStr != null && repRoleStr.toUpperCase().contains("TEACHER"))
                                    ? Role.TEACHER : Role.STUDENT;
                            userRepo.findByCollegeEmailIgnoreCaseAndRole(repEmail, inferredRole)
                                    .ifPresent(owner -> t.setReporterId(owner.getId()));
                        }
                        if (t.getReporterId() == null) {
                            t.setReporterId(0L);
                        }
                        t.setReporterRole(trs.getString("REPORTER_ROLE"));
                        t.setReporterContact(trs.getString("REPORTER_CONTACT"));
                        t.setAssignedStaffId(trs.getString("ASSIGNED_STAFF_ID"));
                        t.setAssignedStaffName(trs.getString("ASSIGNED_STAFF_NAME"));
                        t.setResolutionNotes(trs.getString("RESOLUTION_NOTES"));
                        t.setAiSuggestedSteps(trs.getString("AI_SUGGESTED_STEPS"));
                        t.setAttachmentsJson(trs.getString("ATTACHMENTS_JSON"));
                        t.setResolutionProofJson(trs.getString("RESOLUTION_PROOF_JSON"));
                        t.setSlaRemaining(trs.getString("SLA_REMAINING"));
                        Timestamp cAt = trs.getTimestamp("CREATED_AT");
                        Timestamp uAt = trs.getTimestamp("UPDATED_AT");
                        Timestamp rAt = trs.getTimestamp("RESOLVED_AT");
                        if (cAt != null) t.setCreatedAt(cAt.toInstant());
                        if (uAt != null) t.setUpdatedAt(uAt.toInstant());
                        if (rAt != null) t.setResolvedAt(rAt.toInstant());
                        ticketRepo.saveAndFlush(t);
                    }
                }
            }
        } catch (Exception ignored) {
        }

        try {
            Files.deleteIfExists(legacyMv);
            Files.deleteIfExists(legacyLock);
            Files.deleteIfExists(legacyTrace);
        } catch (Exception ignored) {
        }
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
                    HAVING COUNT(*) = 1 AND MAX(UPPER(kcu.COLUMN_NAME)) IN ('ROLL_NUMBER', 'COLLEGE_EMAIL')
                    """);
            for (Map<String, Object> row : rows) {
                String constraintName = String.valueOf(row.get("CONSTRAINT_NAME"));
                jdbcTemplate.execute("ALTER TABLE USER_ACCOUNTS DROP CONSTRAINT IF EXISTS \"" + constraintName + "\"");
            }
        } catch (Exception ignored) {
        }

        // Also drop any standalone H2 single-column unique indexes on ROLL_NUMBER or COLLEGE_EMAIL
        try {
            List<Map<String, Object>> idxRows = jdbcTemplate.queryForList("""
                    SELECT i.INDEX_NAME
                    FROM INFORMATION_SCHEMA.INDEXES i
                    JOIN INFORMATION_SCHEMA.INDEX_COLUMNS ic
                      ON i.INDEX_NAME = ic.INDEX_NAME
                     AND i.TABLE_SCHEMA = ic.TABLE_SCHEMA
                    WHERE UPPER(i.TABLE_NAME) = 'USER_ACCOUNTS'
                      AND i.INDEX_TYPE_NAME LIKE '%UNIQUE%'
                    GROUP BY i.INDEX_NAME
                    HAVING COUNT(*) = 1 AND MAX(UPPER(ic.COLUMN_NAME)) IN ('ROLL_NUMBER', 'COLLEGE_EMAIL')
                    """);
            for (Map<String, Object> row : idxRows) {
                String indexName = String.valueOf(row.get("INDEX_NAME"));
                jdbcTemplate.execute("DROP INDEX IF EXISTS \"" + indexName + "\"");
            }
        } catch (Exception ignored) {
        }
    }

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
            token.setTokenPassHash(adminTokenPasskeyHash);
            token.setAssignedAdminName("Sovereign Campus Admin");
            token.setAssignedAdminEmail("admin@campusresolve.edu");
            token.setHardwareLabel("YubiKey-5C NFC Hardware Pass #001");
            token.setActive(true);
            tokenRepo.saveAndFlush(token);
        }
    }
}
