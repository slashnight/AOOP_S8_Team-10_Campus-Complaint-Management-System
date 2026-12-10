package com.campusresolve.config;

import com.campusresolve.entity.AdminPhysicalToken;
import com.campusresolve.entity.ComplaintTicket;
import com.campusresolve.entity.Role;
import com.campusresolve.entity.UserAccount;
import com.campusresolve.repository.AdminPhysicalTokenRepository;
import com.campusresolve.repository.ComplaintTicketRepository;
import com.campusresolve.repository.UserAccountRepository;
import com.campusresolve.security.CredentialCryptoService;
import com.campusresolve.security.EncryptedDataVaultService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
public class DataInitializer implements CommandLineRunner {

    private final UserAccountRepository userRepo;
    private final AdminPhysicalTokenRepository tokenRepo;
    private final ComplaintTicketRepository ticketRepo;
    private final JdbcTemplate jdbcTemplate;
    private final EncryptedDataVaultService vaultService;
    private final CredentialCryptoService cryptoService;

    private final String encryptedStaffId;
    private final String encryptedStaffEmail;
    private final String staffPasswordBcryptHash;
    private final String staffBranch;
    private final String encryptedStaff2Id;
    private final String encryptedStaff2Email;
    private final String staff2PasswordBcryptHash;
    private final String staff2Branch;
    private final String adminTokenPasskeyHash;

    public DataInitializer(
            UserAccountRepository userRepo,
            AdminPhysicalTokenRepository tokenRepo,
            ComplaintTicketRepository ticketRepo,
            JdbcTemplate jdbcTemplate,
            EncryptedDataVaultService vaultService,
            CredentialCryptoService cryptoService,
            @Value("${app.complaint.staff.id-enc}") String encryptedStaffId,
            @Value("${app.complaint.staff.email-enc}") String encryptedStaffEmail,
            @Value("${app.complaint.staff.password-hash}") String staffPasswordBcryptHash,
            @Value("${app.complaint.staff.branch:Hyderabad}") String staffBranch,
            @Value("${app.complaint.staff2.id-enc:}") String encryptedStaff2Id,
            @Value("${app.complaint.staff2.email-enc:}") String encryptedStaff2Email,
            @Value("${app.complaint.staff2.password-hash:}") String staff2PasswordBcryptHash,
            @Value("${app.complaint.staff2.branch:Vijayawada}") String staff2Branch,
            @Value("${app.admin.token.passkey-hash}") String adminTokenPasskeyHash) {
        this.userRepo = userRepo;
        this.tokenRepo = tokenRepo;
        this.ticketRepo = ticketRepo;
        this.jdbcTemplate = jdbcTemplate;
        this.vaultService = vaultService;
        this.cryptoService = cryptoService;
        this.encryptedStaffId = encryptedStaffId;
        this.encryptedStaffEmail = encryptedStaffEmail;
        this.staffPasswordBcryptHash = staffPasswordBcryptHash;
        this.staffBranch = staffBranch;
        this.encryptedStaff2Id = encryptedStaff2Id;
        this.encryptedStaff2Email = encryptedStaff2Email;
        this.staff2PasswordBcryptHash = staff2PasswordBcryptHash;
        this.staff2Branch = staff2Branch;
        this.adminTokenPasskeyHash = adminTokenPasskeyHash;
    }

    @Override
    public void run(String... args) {
        migrateLegacyRollNumberConstraint();
        vaultService.restoreFromEncryptedFileIfEmpty();
        seedEncryptedComplaintStaff();
        seedAdminPhysicalTokens();
        backfillMissingTicketBranches();
        vaultService.syncToEncryptedFile();
    }

    private void backfillMissingTicketBranches() {
        try {
            List<ComplaintTicket> all = ticketRepo.findAll();
            boolean changed = false;
            for (ComplaintTicket t : all) {
                if (t.getBranch() == null || t.getBranch().isBlank()) {
                    String resolvedBranch = null;
                    if (t.getReporterId() != null) {
                        resolvedBranch = userRepo.findById(t.getReporterId())
                                .map(UserAccount::getBranch)
                                .orElse(null);
                    }
                    t.setBranch(resolvedBranch != null && !resolvedBranch.isBlank() ? resolvedBranch.trim() : "General");
                    ticketRepo.save(t);
                    changed = true;
                }
            }
            if (changed) ticketRepo.flush();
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
        upsertEncryptedStaffAccount(
                "Complaint Management Staff - " + staffBranch,
                encryptedStaffId,
                encryptedStaffEmail,
                staffPasswordBcryptHash,
                staffBranch
        );
        if (encryptedStaff2Id != null && !encryptedStaff2Id.isBlank()
                && encryptedStaff2Email != null && !encryptedStaff2Email.isBlank()
                && staff2PasswordBcryptHash != null && !staff2PasswordBcryptHash.isBlank()) {
            upsertEncryptedStaffAccount(
                    "Complaint Management Staff - " + staff2Branch,
                    encryptedStaff2Id,
                    encryptedStaff2Email,
                    staff2PasswordBcryptHash,
                    staff2Branch
            );
        }
    }

    private void upsertEncryptedStaffAccount(
            String displayName,
            String encId,
            String encEmail,
            String bcryptHash,
            String branchName) {
        String targetPlainId = cryptoService.decryptAtRest(encId);
        List<UserAccount> existingStaff = userRepo.findByRole(Role.COMPLAINT_STAFF);
        UserAccount matched = null;
        for (UserAccount acc : existingStaff) {
            String candidatePlainId = cryptoService.decryptAtRest(acc.getRollNumber());
            if (cryptoService.constantTimeEqualsIgnoreCase(targetPlainId, candidatePlainId)) {
                if (matched == null) {
                    matched = acc;
                } else {
                    userRepo.delete(acc);
                }
            }
        }
        userRepo.flush();

        if (matched == null) {
            matched = new UserAccount();
        }

        matched.setName(displayName);
        matched.setRollNumber(encId);
        matched.setBranch(branchName != null && !branchName.isBlank() ? branchName.trim() : "General");
        matched.setDepartment("Complaint Management Cell");
        matched.setCollegeEmail(encEmail);
        matched.setPhoneNumber("ENCRYPTED");
        matched.setPasswordHash(bcryptHash);
        matched.setRole(Role.COMPLAINT_STAFF);
        matched.setMfaEnabled(true);
        matched.setActive(true);
        userRepo.saveAndFlush(matched);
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
