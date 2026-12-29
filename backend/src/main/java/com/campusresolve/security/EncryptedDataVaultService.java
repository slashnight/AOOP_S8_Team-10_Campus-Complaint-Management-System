package com.campusresolve.security;

import com.campusresolve.entity.AdminPhysicalToken;
import com.campusresolve.entity.ComplaintTicket;
import com.campusresolve.entity.Role;
import com.campusresolve.entity.UserAccount;
import com.campusresolve.repository.AdminPhysicalTokenRepository;
import com.campusresolve.repository.ComplaintTicketRepository;
import com.campusresolve.repository.UserAccountRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.List;

/**
 * Persists and restores all application entities (Users, Complaint Tickets, Hardware Tokens)
 * inside an AES-256-GCM authenticated encrypted local file (`backend/data/campusresolve-vault.enc`)
 * alongside the H2 `CIPHER=AES` encrypted database file. Both reside in git-ignored `backend/data/`.
 */
@Service
public class EncryptedDataVaultService {

    private static final Logger log = LoggerFactory.getLogger(EncryptedDataVaultService.class);

    private final UserAccountRepository userRepo;
    private final ComplaintTicketRepository ticketRepo;
    private final AdminPhysicalTokenRepository tokenRepo;
    private final CredentialCryptoService cryptoService;
    private final ObjectMapper objectMapper;
    private final boolean vaultEnabled;
    private final Path vaultFilePath;

    public record VaultSnapshot(
            String version,
            Instant exportedAt,
            List<UserAccount> users,
            List<ComplaintTicket> tickets,
            List<AdminPhysicalToken> adminTokens
    ) {}

    public EncryptedDataVaultService(
            UserAccountRepository userRepo,
            ComplaintTicketRepository ticketRepo,
            AdminPhysicalTokenRepository tokenRepo,
            CredentialCryptoService cryptoService,
            ObjectMapper objectMapper,
            @Value("${app.vault.enabled:true}") boolean vaultEnabled,
            @Value("${app.vault.file-path:}") String configuredPath) {
        this.userRepo = userRepo;
        this.ticketRepo = ticketRepo;
        this.tokenRepo = tokenRepo;
        this.cryptoService = cryptoService;
        this.objectMapper = objectMapper;
        this.vaultEnabled = vaultEnabled;
        if (configuredPath != null && !configuredPath.isBlank()) {
            this.vaultFilePath = Paths.get(configuredPath).toAbsolutePath().normalize();
        } else {
            Path dataDir = Files.isDirectory(Paths.get("backend"))
                    ? Paths.get("backend/data")
                    : Paths.get("data");
            this.vaultFilePath = dataDir.resolve("campusresolve-vault.enc").toAbsolutePath().normalize();
        }
    }

    /**
     * Encrypts all current Users, Tickets, and Admin Physical Tokens with AES-256-GCM
     * and writes ciphertext (`ENCv1:...`) atomically to `campusresolve-vault.enc`.
     */
    public synchronized void syncToEncryptedFile() {
        if (!vaultEnabled) return;
        try {
            Files.createDirectories(vaultFilePath.getParent());
            VaultSnapshot snapshot = new VaultSnapshot(
                    "1.0",
                    Instant.now(),
                    userRepo.findAll(),
                    ticketRepo.findAll(),
                    tokenRepo.findAll()
            );
            String json = objectMapper.writeValueAsString(snapshot);
            String encryptedPayload = cryptoService.encryptAtRest(json);
            Files.writeString(
                    vaultFilePath,
                    encryptedPayload,
                    StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.WRITE
            );
        } catch (Exception ex) {
            log.warn("Encrypted vault sync failed for {}: {}", vaultFilePath, ex.getMessage());
        }
    }

    /**
     * Restores data from `campusresolve-vault.enc` if the database is empty on startup.
     */
    public synchronized void restoreFromEncryptedFileIfEmpty() {
        if (!vaultEnabled || !Files.exists(vaultFilePath)) return;
        if (userRepo.count() > 0 || ticketRepo.count() > 0) return;
        try {
            String encryptedPayload = Files.readString(vaultFilePath, StandardCharsets.UTF_8).trim();
            if (encryptedPayload.isEmpty()) return;
            String json = cryptoService.decryptAtRest(encryptedPayload);
            VaultSnapshot snapshot = objectMapper.readValue(json, VaultSnapshot.class);

            if (snapshot.adminTokens() != null) {
                for (AdminPhysicalToken t : snapshot.adminTokens()) {
                    t.setId(null);
                    tokenRepo.save(t);
                }
                tokenRepo.flush();
            }

            if (snapshot.users() != null) {
                for (UserAccount u : snapshot.users()) {
                    u.setId(null);
                    userRepo.save(u);
                }
                userRepo.flush();
            }

            if (snapshot.tickets() != null) {
                for (ComplaintTicket ticket : snapshot.tickets()) {
                    ticket.setId(null);
                    if (ticket.getReporterEmail() != null) {
                        Role inferredRole =
                                (ticket.getReporterRole() != null && ticket.getReporterRole().toUpperCase().contains("TEACHER"))
                                        ? Role.TEACHER
                                        : Role.STUDENT;
                        userRepo.findByCollegeEmailIgnoreCaseAndRole(ticket.getReporterEmail(), inferredRole)
                                .ifPresent(owner -> ticket.setReporterId(owner.getId()));
                    }
                    ticketRepo.save(ticket);
                }
                ticketRepo.flush();
            }
        } catch (Exception ex) {
            log.warn("Encrypted vault restore failed for {}: {}", vaultFilePath, ex.getMessage());
        }
    }
}
