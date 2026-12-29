package com.campusresolve.controller;

import com.campusresolve.dto.AuthDtos.*;
import com.campusresolve.entity.AdminPhysicalToken;
import com.campusresolve.entity.Role;
import com.campusresolve.entity.UserAccount;
import com.campusresolve.repository.AdminPhysicalTokenRepository;
import com.campusresolve.repository.UserAccountRepository;
import com.campusresolve.security.CanaryDecoyRegistry;
import com.campusresolve.security.CredentialCryptoService;
import com.campusresolve.security.EncryptedDataVaultService;
import com.campusresolve.security.JwtService;
import com.campusresolve.service.CredentialUniquenessValidator;
import com.campusresolve.service.TotpMfaService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Claims;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final UserAccountRepository userRepo;
    private final AdminPhysicalTokenRepository tokenRepo;
    private final PasswordEncoder passwordEncoder;
    private final TotpMfaService totpService;
    private final JwtService jwtService;
    private final CredentialCryptoService cryptoService;
    private final EncryptedDataVaultService vaultService;
    private final ObjectMapper objectMapper;
    private final CredentialUniquenessValidator uniquenessValidator;

    public AuthController(UserAccountRepository userRepo,
                          AdminPhysicalTokenRepository tokenRepo,
                          PasswordEncoder passwordEncoder,
                          TotpMfaService totpService,
                          JwtService jwtService,
                          CredentialCryptoService cryptoService,
                          EncryptedDataVaultService vaultService,
                          ObjectMapper objectMapper,
                          CredentialUniquenessValidator uniquenessValidator) {
        this.userRepo = userRepo;
        this.tokenRepo = tokenRepo;
        this.passwordEncoder = passwordEncoder;
        this.totpService = totpService;
        this.jwtService = jwtService;
        this.cryptoService = cryptoService;
        this.vaultService = vaultService;
        this.objectMapper = objectMapper;
        this.uniquenessValidator = uniquenessValidator;
    }

    /**
     * Exposes RSA-2048 OAEP (SHA-256) SPKI public key so browsers encrypt sensitive login credentials in transit.
     */
    @GetMapping("/public-key")
    public ResponseEntity<?> getTransportPublicKey() {
        return ResponseEntity.ok(Map.of(
                "publicKey", cryptoService.getPublicKeySpkiBase64(),
                "algorithm", "RSA-OAEP-256"
        ));
    }

    /**
     * Student & Teacher Registration ONLY.
     * Collects and permanently stores Name, Roll Number, Branch, Department,
     * College Mail, Phone Number, Password, Role, and MFA Secret so the user
     * can log in using the same credentials anytime later.
     */
    @PostMapping("/register")
    @Transactional
    public ResponseEntity<?> register(@Valid @RequestBody RegisterRequest req) {
        Role targetRole;
        try {
            targetRole = Role.valueOf(req.role().trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid role specified."));
        }

        if (targetRole != Role.STUDENT && targetRole != Role.TEACHER) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Self-registration is strictly restricted to Students and Teachers."));
        }

        if (!req.password().equals(req.confirmPassword())) {
            return ResponseEntity.badRequest().body(Map.of("error", "Password and Confirm Password do not match."));
        }

        if (req.password().length() < 6) {
            return ResponseEntity.badRequest().body(Map.of("error", "Password must be at least 6 characters."));
        }

        String normalizedEmail = req.collegeEmail().trim().toLowerCase();
        String normalizedRoll = req.rollNumber().trim().toUpperCase();
        String trimmedPhone = req.phoneNumber().trim();

        // Check decrypted database records across all non-Admin roles (STUDENT, TEACHER, COMPLAINT_STAFF)
        // so no two people can share a Full Name, Roll Number / ID, College Mail, or Phone Number
        uniquenessValidator.validateForRole(targetRole, req.name().trim(), normalizedRoll, normalizedEmail, trimmedPhone, null);

        UserAccount user = new UserAccount();
        String secret = totpService.generateSecret();

        user.setName(req.name().trim());
        user.setRollNumber(normalizedRoll);
        user.setBranch(req.branch().trim());
        user.setDepartment(req.department().trim());
        user.setCollegeEmail(normalizedEmail);
        user.setPhoneNumber(trimmedPhone);
        user.setPasswordHash(passwordEncoder.encode(req.password()));
        user.setRole(targetRole);
        user.setMfaSecret(secret);
        user.setMfaEnabled(false);
        user.setActive(true);

        UserAccount saved = userRepo.saveAndFlush(user);
        vaultService.syncToEncryptedFile();

        String otpauthUri = totpService.buildOtpAuthUri(saved.getCollegeEmail(), targetRole.name(), secret);
        String qrCodeDataUrl = totpService.generateQrCodeDataUrl(otpauthUri);
        String pendingToken = jwtService.generateMfaPendingToken(saved.getId(), saved.getCollegeEmail(), targetRole.name());

        return ResponseEntity.ok(new MfaChallengeResponse(
                true,
                true,
                pendingToken,
                qrCodeDataUrl,
                secret,
                otpauthUri,
                "Details saved! Scan the QR code with Google or Microsoft Authenticator and enter the 6-digit code to complete activation."
        ));
    }

    /**
     * Student & Teacher Login -> verifies stored credentials (College Mail, Roll Number, or Phone Number + Password)
     * and triggers MFA code verification so returning users can log in anytime.
     */
    @PostMapping("/login")
    @Transactional
    public ResponseEntity<?> loginStudentOrTeacher(@Valid @RequestBody StudentTeacherLoginRequest req) {
        Role targetRole;
        try {
            targetRole = Role.valueOf(req.role().trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid role."));
        }

        if (targetRole != Role.STUDENT && targetRole != Role.TEACHER) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Use the dedicated portal for Complaint Staff or Admin."));
        }

        String id = req.identifier().trim();
        Optional<UserAccount> userOpt = userRepo.findByCollegeEmailIgnoreCaseAndRole(id, targetRole);
        if (userOpt.isEmpty()) {
            userOpt = userRepo.findByRollNumberIgnoreCaseAndRole(id, targetRole);
        }
        if (userOpt.isEmpty()) {
            userOpt = userRepo.findByPhoneNumberAndRole(id, targetRole);
        }

        if (userOpt.isEmpty() || !passwordEncoder.matches(req.password(), userOpt.get().getPasswordHash())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Invalid credentials for the " + targetRole.name() + " portal. Please check your details or register first."));
        }

        UserAccount user = userOpt.get();

        if (user.getMfaSecret() == null || user.getMfaSecret().isBlank()) {
            user.setMfaSecret(totpService.generateSecret());
            userRepo.saveAndFlush(user);
        }

        String pendingToken = jwtService.generateMfaPendingToken(user.getId(), user.getCollegeEmail(), user.getRole().name());

        if (!user.isMfaEnabled()) {
            String otpauthUri = totpService.buildOtpAuthUri(user.getCollegeEmail(), user.getRole().name(), user.getMfaSecret());
            String qrCodeDataUrl = totpService.generateQrCodeDataUrl(otpauthUri);
            return ResponseEntity.ok(new MfaChallengeResponse(
                    true,
                    true,
                    pendingToken,
                    qrCodeDataUrl,
                    user.getMfaSecret(),
                    otpauthUri,
                    "Complete MFA setup by scanning the QR code and entering your 6-digit authenticator code."
            ));
        }

        // Security: NEVER return mfaSecret, QR code, or otpauthUri for already-enrolled returning users before 2FA passes!
        return ResponseEntity.ok(new MfaChallengeResponse(
                true,
                false,
                pendingToken,
                null,
                null,
                null,
                "Welcome back, " + user.getName() + "! Enter the 6-digit MFA code from your Authenticator app."
        ));
    }

    /**
     * Verifies 6-digit TOTP MFA code, marks account verified, and returns JWT + stored user profile.
     */
    @PostMapping("/mfa/verify")
    @Transactional
    public ResponseEntity<?> verifyMfa(@Valid @RequestBody MfaVerifyRequest req, HttpServletResponse response) {
        Claims claims;
        try {
            claims = jwtService.parseToken(req.pendingToken());
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "MFA session expired. Please sign in again."));
        }

        if (!"MFA_PENDING".equals(claims.get("tokenType", String.class))) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid MFA token."));
        }

        Number uidNum = claims.get("uid", Number.class);
        if (uidNum == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Invalid user claim."));
        }
        Optional<UserAccount> userOpt = userRepo.findById(uidNum.longValue());
        if (userOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "User not found."));
        }

        UserAccount user = userOpt.get();
        if (!totpService.verifyCode(user.getMfaSecret(), req.code().trim())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Invalid 6-digit MFA verification code. Please check your Authenticator app."));
        }

        String pendingToken = jwtService.generateMfaPendingToken(user.getId(), user.getCollegeEmail(), user.getRole().name());

        if (!user.isMfaEnabled()) {
            user.setMfaEnabled(true);
            user = userRepo.saveAndFlush(user);
            vaultService.syncToEncryptedFile();
        }

        String accessToken = jwtService.generateAccessToken(
                user.getId(), user.getCollegeEmail(), user.getRole().name(), user.getRollNumber(), user.getBranch());
        attachMediaAuthCookie(response, accessToken, user.getRole().name());

        return ResponseEntity.ok(new AuthSuccessResponse(
                accessToken,
                UserSummary.fromEntity(user),
                "MFA verified. Welcome to CampusResolve, " + user.getName() + "!"
        ));
    }

    /**
     * Complaint Folder Login ONLY (NO Registration).
     * Supports RSA-2048 OAEP encrypted envelopes in transit and verifies against
     * AES-256-GCM + BCrypt-12 encrypted credentials at rest in constant time.
     */
    @PostMapping("/complaint/login")
    @Transactional
    public ResponseEntity<?> loginComplaintStaff(@RequestBody ComplaintStaffLoginRequest req, HttpServletResponse response) {
        String idNo;
        String email;
        String password;
        String branch;

        if (req.encryptedPayload() != null && !req.encryptedPayload().isBlank()) {
            try {
                String json = cryptoService.decryptRsaOaepPayload(req.encryptedPayload().trim());
                JsonNode node = objectMapper.readTree(json);
                if (node.hasNonNull("ts")) {
                    long ts = node.get("ts").asLong(0L);
                    if (Math.abs(System.currentTimeMillis() - ts) > 600_000L) {
                        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                                .body(Map.of("error", "Encrypted login token expired. Please try again."));
                    }
                }
                idNo = node.path("idNo").asText("");
                email = node.path("email").asText("");
                password = node.path("password").asText("");
                branch = node.path("branch").asText("");
            } catch (Exception e) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(Map.of("error", "Invalid encrypted credential payload."));
            }
        } else {
            idNo = req.idNo() != null ? req.idNo() : "";
            email = req.email() != null ? req.email() : "";
            password = req.password() != null ? req.password() : "";
            branch = req.branch() != null ? req.branch() : "";
        }

        if (idNo.isBlank() || email.isBlank() || password.isBlank()) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "ID No, Email, and Password are all required."));
        }

        if (CanaryDecoyRegistry.containsDecoySecret(idNo)
                || CanaryDecoyRegistry.containsDecoySecret(email)
                || CanaryDecoyRegistry.containsDecoySecret(password)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of(
                            "errorCode", "HONEYTOKEN_INTRUSION_BLOCKED",
                            "error", "Decoy canary credential detected. Reverse-engineering intrusion attempt blocked."
                    ));
        }

        List<UserAccount> staffAccounts = userRepo.findByRole(Role.COMPLAINT_STAFF);
        UserAccount matchedStaff = null;

        for (UserAccount candidate : staffAccounts) {
            if (!candidate.isActive()) continue;
            String candidateId = cryptoService.decryptAtRest(candidate.getRollNumber());
            String candidateEmail = cryptoService.decryptAtRest(candidate.getCollegeEmail());

            boolean idMatch = cryptoService.constantTimeEqualsIgnoreCase(idNo, candidateId);
            boolean emailMatch = cryptoService.constantTimeEqualsIgnoreCase(email, candidateEmail);
            boolean passMatch = passwordEncoder.matches(password, candidate.getPasswordHash());

            if (idMatch && emailMatch && passMatch) {
                matchedStaff = candidate;
            }
        }

        if (matchedStaff == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Invalid Complaint Staff ID No, Email, or Password."));
        }

        String assignedBranch = matchedStaff.getBranch() != null ? matchedStaff.getBranch().trim() : "";
        boolean isGenericBranch = assignedBranch.isBlank()
                || assignedBranch.equalsIgnoreCase("Campus Operations")
                || assignedBranch.equalsIgnoreCase("Ops")
                || assignedBranch.equalsIgnoreCase("General");

        String activeBranch;
        if (!branch.isBlank()) {
            if (!isGenericBranch && !assignedBranch.equalsIgnoreCase(branch.trim())) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(Map.of("error", "Invalid Branch for this Complaint Staff account. Please enter your assigned branch."));
            }
            activeBranch = !isGenericBranch ? assignedBranch : branch.trim();
        } else {
            activeBranch = !assignedBranch.isBlank() ? assignedBranch : "General";
        }
        matchedStaff.setBranch(activeBranch);
        matchedStaff = userRepo.saveAndFlush(matchedStaff);
        vaultService.syncToEncryptedFile();

        String accessToken = jwtService.generateAccessToken(
                matchedStaff.getId(), "staff-" + matchedStaff.getId(), matchedStaff.getRole().name(), "STAFF-ENCRYPTED", activeBranch);
        attachMediaAuthCookie(response, accessToken, matchedStaff.getRole().name());

        return ResponseEntity.ok(new AuthSuccessResponse(
                accessToken,
                UserSummary.fromEntity(matchedStaff),
                "Technician / Complaint Staff authenticated for branch: " + activeBranch
        ));
    }

    /**
     * Admin Portal Login via Physical Token Pass ONLY.
     * Supports RSA-2048 OAEP encrypted transport envelopes and BCrypt-12 passkey verification.
     */
    @PostMapping("/admin/token-login")
    @Transactional
    public ResponseEntity<?> loginAdminWithPhysicalToken(@RequestBody AdminTokenLoginRequest req, HttpServletResponse response) {
        String tokenSerial;
        String tokenPasskey;
        if (req.encryptedPayload() != null && !req.encryptedPayload().isBlank()) {
            try {
                String json = cryptoService.decryptRsaOaepPayload(req.encryptedPayload().trim());
                JsonNode node = objectMapper.readTree(json);
                if (node.hasNonNull("ts")) {
                    long ts = node.get("ts").asLong(0L);
                    if (Math.abs(System.currentTimeMillis() - ts) > 600_000L) {
                        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                                .body(Map.of("error", "Encrypted hardware token envelope expired. Please try again."));
                    }
                }
                tokenSerial = node.path("tokenSerial").asText("");
                tokenPasskey = node.path("tokenPasskey").asText("");
            } catch (Exception e) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(Map.of("error", "Invalid encrypted hardware token payload."));
            }
        } else {
            tokenSerial = req.tokenSerial() != null ? req.tokenSerial() : "";
            tokenPasskey = req.tokenPasskey() != null ? req.tokenPasskey() : "";
        }

        if (tokenSerial.isBlank() || tokenPasskey.isBlank()) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Physical Token Serial and Hardware Passkey are required."));
        }

        if (CanaryDecoyRegistry.containsDecoySecret(tokenSerial)
                || CanaryDecoyRegistry.containsDecoySecret(tokenPasskey)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of(
                            "errorCode", "HONEYTOKEN_INTRUSION_BLOCKED",
                            "error", "Decoy canary hardware token detected. Reverse-engineering intrusion attempt blocked."
                    ));
        }

        Optional<AdminPhysicalToken> tokenOpt = tokenRepo.findByTokenSerialIgnoreCaseAndActiveTrue(tokenSerial.trim());
        if (tokenOpt.isEmpty() || !passwordEncoder.matches(tokenPasskey.trim(), tokenOpt.get().getTokenPassHash())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Physical Token Pass rejected. Insert or provide a valid authorized hardware token."));
        }

        AdminPhysicalToken physicalToken = tokenOpt.get();
        physicalToken.setLastUsedAt(Instant.now());
        tokenRepo.saveAndFlush(physicalToken);

        UserAccount adminUser = userRepo.findByCollegeEmailIgnoreCaseAndRole(physicalToken.getAssignedAdminEmail(), Role.ADMIN)
                .orElseGet(() -> {
                    UserAccount u = new UserAccount();
                    u.setName(physicalToken.getAssignedAdminName());
                    u.setRollNumber(physicalToken.getTokenSerial());
                    u.setCollegeEmail(physicalToken.getAssignedAdminEmail());
                    u.setDepartment("Central Administration");
                    u.setBranch("All Campuses");
                    u.setRole(Role.ADMIN);
                    u.setPasswordHash(passwordEncoder.encode(tokenPasskey));
                    u.setMfaEnabled(true);
                    return userRepo.saveAndFlush(u);
                });

        String accessToken = jwtService.generateAccessToken(
                adminUser.getId(), adminUser.getCollegeEmail(), Role.ADMIN.name(), physicalToken.getTokenSerial());
        attachMediaAuthCookie(response, accessToken, Role.ADMIN.name());
        vaultService.syncToEncryptedFile();

        return ResponseEntity.ok(new AuthSuccessResponse(
                accessToken,
                UserSummary.fromEntity(adminUser),
                "Physical Token Pass verified (" + physicalToken.getHardwareLabel() + "). Sovereign Admin access granted."
        ));
    }

    private void attachMediaAuthCookie(HttpServletResponse response, String jwt, String role) {
        Cookie cookie = new Cookie("CR_MEDIA_AUTH", jwt);
        cookie.setHttpOnly(true);
        cookie.setSecure(true);
        cookie.setPath("/uploads");
        cookie.setAttribute("SameSite", "Lax");
        cookie.setMaxAge("ADMIN".equalsIgnoreCase(role) ? 7200 : 86400);
        response.addCookie(cookie);
    }
}
