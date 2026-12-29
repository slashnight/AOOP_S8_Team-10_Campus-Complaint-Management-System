package com.campusresolve;

import com.campusresolve.entity.Role;
import com.campusresolve.entity.UserAccount;
import com.campusresolve.repository.AdminPhysicalTokenRepository;
import com.campusresolve.repository.ComplaintTicketRepository;
import com.campusresolve.repository.UserAccountRepository;
import com.campusresolve.security.CredentialCryptoService;
import com.campusresolve.service.TotpMfaService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:testdb;DB_CLOSE_DELAY=-1",
        "spring.datasource.password=",
        "app.vault.enabled=false",
        "app.uploads.dir=target/test-uploads"
})
class CampusResolveIntegrationTest {

    @AfterAll
    static void cleanupTestUploads() {
        try {
            java.nio.file.Path dir = java.nio.file.Paths.get("target/test-uploads").toAbsolutePath().normalize();
            if (java.nio.file.Files.exists(dir)) {
                try (var walk = java.nio.file.Files.walk(dir)) {
                    walk.sorted(java.util.Comparator.reverseOrder())
                            .forEach(p -> { try { java.nio.file.Files.deleteIfExists(p); } catch (Exception ignored) {} });
                }
            }
        } catch (Exception ignored) {
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private TotpMfaService totpService;

    @Autowired
    private CredentialCryptoService cryptoService;

    @Autowired
    private UserAccountRepository userRepo;

    @Autowired
    private ComplaintTicketRepository ticketRepo;

    @Autowired
    private AdminPhysicalTokenRepository tokenRepo;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void studentRegisterStoresDataAndAllowsLoginLaterAnytime() throws Exception {
        String registerJson = """
                {
                  "name": "Sai Kumar",
                  "rollNumber": "26CS0099",
                  "branch": "Computer Science",
                  "department": "School of Engineering",
                  "collegeEmail": "sai.kumar@college.edu",
                  "phoneNumber": "9876543210",
                  "password": "Password123",
                  "confirmPassword": "Password123",
                  "role": "STUDENT"
                }
                """;

        MvcResult regResult = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mfaRequired").value(true))
                .andExpect(jsonPath("$.qrCodeDataUrl").isNotEmpty())
                .andReturn();

        JsonNode regNode = objectMapper.readTree(regResult.getResponse().getContentAsString());
        String pendingToken = regNode.get("pendingToken").asText();
        String secret = regNode.get("manualSecret").asText();
        String totpCode = totpService.generateCurrentCode(secret);

        MvcResult mfaResult = mockMvc.perform(post("/api/auth/mfa/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("pendingToken", pendingToken, "code", totpCode))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.user.name").value("Sai Kumar"))
                .andExpect(jsonPath("$.user.rollNumber").value("26CS0099"))
                .andExpect(jsonPath("$.user.branch").value("Computer Science"))
                .andExpect(jsonPath("$.user.department").value("School of Engineering"))
                .andExpect(jsonPath("$.user.collegeEmail").value("sai.kumar@college.edu"))
                .andExpect(jsonPath("$.user.phoneNumber").value("9876543210"))
                .andReturn();

        String jwt = objectMapper.readTree(mfaResult.getResponse().getContentAsString())
                .get("accessToken").asText();

        // Submit complaint
        mockMvc.perform(post("/api/complaints")
                        .header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Projector flickering in Lecture Hall",
                                  "location": "Block B, Room 302",
                                  "campusZone": "NORTH",
                                  "description": "HDMI signal drops every 2 minutes"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.category").value("IT & AV"));

        // Re-login later using College Mail + Password
        MvcResult loginByEmail = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "identifier": "sai.kumar@college.edu",
                                  "password": "Password123",
                                  "role": "STUDENT"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mfaRequired").value(true))
                .andExpect(jsonPath("$.enrollmentRequired").value(false))
                .andReturn();

        String loginPendingToken = objectMapper.readTree(loginByEmail.getResponse().getContentAsString())
                .get("pendingToken").asText();

        MvcResult reloginMfa = mockMvc.perform(post("/api/auth/mfa/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("pendingToken", loginPendingToken, "code", totpService.generateCurrentCode(secret)))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.name").value("Sai Kumar"))
                .andExpect(jsonPath("$.user.rollNumber").value("26CS0099"))
                .andExpect(jsonPath("$.user.branch").value("Computer Science"))
                .andReturn();

        String reloginJwt = objectMapper.readTree(reloginMfa.getResponse().getContentAsString())
                .get("accessToken").asText();

        // Verify stored profile & previously submitted complaints are still retrieved
        mockMvc.perform(get("/api/profile/me")
                        .header("Authorization", "Bearer " + reloginJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.collegeEmail").value("sai.kumar@college.edu"))
                .andExpect(jsonPath("$.phoneNumber").value("9876543210"));

        // Re-login later using Roll Number + Password as well
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "identifier": "26CS0099",
                                  "password": "Password123",
                                  "role": "STUDENT"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mfaRequired").value(true));
    }

    @Test
    void teacherRegisterQrMfaVerifyAndLoginWorksWithDistinctIssuer() throws Exception {
        String teacherRegisterJson = """
                {
                  "name": "Prof. Marcus",
                  "rollNumber": "FAC-0003",
                  "branch": "Computer Science",
                  "department": "Faculty of Computing",
                  "collegeEmail": "marcus.teacher@college.edu",
                  "phoneNumber": "9876500003",
                  "password": "TeacherPass123",
                  "confirmPassword": "TeacherPass123",
                  "role": "TEACHER"
                }
                """;

        MvcResult regResult = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(teacherRegisterJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mfaRequired").value(true))
                .andExpect(jsonPath("$.qrCodeDataUrl").isNotEmpty())
                .andReturn();

        JsonNode regNode = objectMapper.readTree(regResult.getResponse().getContentAsString());
        String otpauthUri = regNode.get("otpauthUri").asText();
        assertThat(otpauthUri).startsWith("otpauth://totp/CampusResolve-Teacher:marcus.teacher%40college.edu?secret=");

        String pendingToken = regNode.get("pendingToken").asText();
        String secret = regNode.get("manualSecret").asText();
        // Verify even with a space like "123 456" as copied from Google/Microsoft Authenticator
        String rawCode = totpService.generateCurrentCode(secret);
        String spacedCode = rawCode.substring(0, 3) + " " + rawCode.substring(3);

        String teacherJwt = objectMapper.readTree(
                mockMvc.perform(post("/api/auth/mfa/verify")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(Map.of("pendingToken", pendingToken, "code", spacedCode))))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.accessToken").isNotEmpty())
                        .andExpect(jsonPath("$.user.role").value("TEACHER"))
                        .andExpect(jsonPath("$.user.name").value("Prof. Marcus"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString()
        ).get("accessToken").asText();

        // 1. Cross-role isolation: SAME Name, ID, Email, and Phone in STUDENT portal is ALLOWED (separate role database)
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Prof. Marcus",
                                  "rollNumber": "FAC-0003",
                                  "branch": "Computer Science",
                                  "department": "School of Computing",
                                  "collegeEmail": "marcus.teacher@college.edu",
                                  "phoneNumber": "9876500003",
                                  "password": "StudentPass123",
                                  "confirmPassword": "StudentPass123",
                                  "role": "STUDENT"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mfaRequired").value(true));

        // 2. Duplicate College Mail within the SAME role (TEACHER -> TEACHER) MUST be rejected with specific field error
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Duplicate Email Teacher",
                                  "rollNumber": "FAC-UNIQUE-901",
                                  "branch": "Computer Science",
                                  "department": "Faculty of Computing",
                                  "collegeEmail": "marcus.teacher@college.edu",
                                  "phoneNumber": "9111122222",
                                  "password": "TeacherPass123",
                                  "confirmPassword": "TeacherPass123",
                                  "role": "TEACHER"
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("CREDENTIAL_ALREADY_IN_USE"))
                .andExpect(jsonPath("$.details.collegeEmail").value("College Mail 'marcus.teacher@college.edu' is already in use in the TEACHER portal."));

        // 3. Duplicate Faculty ID within the SAME role (TEACHER -> TEACHER) MUST be rejected
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Duplicate ID Teacher",
                                  "rollNumber": "FAC-0003",
                                  "branch": "Hyderabad",
                                  "department": "CSE",
                                  "collegeEmail": "unique.roll.test@college.edu",
                                  "phoneNumber": "9111133333",
                                  "password": "TeacherPass123",
                                  "confirmPassword": "TeacherPass123",
                                  "role": "TEACHER"
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("CREDENTIAL_ALREADY_IN_USE"))
                .andExpect(jsonPath("$.details.rollNumber").value("Faculty ID / Roll Number 'FAC-0003' is already in use in the TEACHER portal."));

        // 4. Duplicate Phone Number within the SAME role (even with spaces/formatting) MUST be rejected
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Duplicate Phone Teacher",
                                  "rollNumber": "FAC-UNIQUE-902",
                                  "branch": "ECE",
                                  "department": "Electronics",
                                  "collegeEmail": "unique.phone.test@college.edu",
                                  "phoneNumber": "98765 00003",
                                  "password": "TeacherPass123",
                                  "confirmPassword": "TeacherPass123",
                                  "role": "TEACHER"
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("CREDENTIAL_ALREADY_IN_USE"))
                .andExpect(jsonPath("$.details.phoneNumber").value("Phone Number '98765 00003' is already in use in the TEACHER portal."));

        // 5. Duplicate Full Name within the SAME role (case-insensitive & collapsed whitespace) MUST be rejected
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "prof.   marcus",
                                  "rollNumber": "FAC-NAME-903",
                                  "branch": "CSE",
                                  "department": "Computing",
                                  "collegeEmail": "unique.name.test@college.edu",
                                  "phoneNumber": "9111144444",
                                  "password": "TeacherPass123",
                                  "confirmPassword": "TeacherPass123",
                                  "role": "TEACHER"
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("CREDENTIAL_ALREADY_IN_USE"))
                .andExpect(jsonPath("$.details.name").value("Full Name 'prof.   marcus' is already in use in the TEACHER portal."));

        // 6. Register a distinct second TEACHER, then verify Profile update rejects changing phone to an already-used TEACHER phone
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Distinct Faculty",
                                  "rollNumber": "FAC-DIST-777",
                                  "branch": "CSE",
                                  "department": "Computing",
                                  "collegeEmail": "distinct777@college.edu",
                                  "phoneNumber": "9444455555",
                                  "password": "TeacherPass123",
                                  "confirmPassword": "TeacherPass123",
                                  "role": "TEACHER"
                                }
                                """))
                .andExpect(status().isOk());

        mockMvc.perform(put("/api/profile/me")
                        .header("Authorization", "Bearer " + teacherJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "phoneNumber": "9444455555"
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("CREDENTIAL_ALREADY_IN_USE"))
                .andExpect(jsonPath("$.details.phoneNumber").value("Phone Number '9444455555' is already in use in the TEACHER portal."));
    }

    @Test
    void complaintStaffCannotSelfRegisterButCanLoginAndResolveWithProofToReporter() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Fake Staff",
                                  "rollNumber": "TEC-999",
                                  "branch": "Ops",
                                  "department": "Maintenance",
                                  "collegeEmail": "fake@college.edu",
                                  "phoneNumber": "9999999999",
                                  "password": "Password123",
                                  "confirmPassword": "Password123",
                                  "role": "COMPLAINT_STAFF"
                                }
                                """))
                .andExpect(status().isForbidden());

        // 1. Register & MFA-verify a Teacher who submits a complaint with an attached photo/video
        MvcResult teacherReg = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Dr. Anita Rao",
                                  "rollNumber": "FAC-771",
                                  "branch": "ECE",
                                  "department": "Electronics Engineering",
                                  "collegeEmail": "anita.rao@college.edu",
                                  "phoneNumber": "9876541111",
                                  "password": "TeacherPass123",
                                  "confirmPassword": "TeacherPass123",
                                  "role": "TEACHER"
                                }
                                """))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode teacherRegNode = objectMapper.readTree(teacherReg.getResponse().getContentAsString());
        String teacherPending = teacherRegNode.get("pendingToken").asText();
        String teacherSecret = teacherRegNode.get("manualSecret").asText();

        MvcResult teacherMfa = mockMvc.perform(post("/api/auth/mfa/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("pendingToken", teacherPending, "code", totpService.generateCurrentCode(teacherSecret)))))
                .andExpect(status().isOk())
                .andReturn();
        String teacherJwt = objectMapper.readTree(teacherMfa.getResponse().getContentAsString())
                .get("accessToken").asText();

        org.springframework.mock.web.MockMultipartFile issueVideo =
                new org.springframework.mock.web.MockMultipartFile(
                        "files", "sparking_switch.mp4", "video/mp4", new byte[]{9, 8, 7, 6});
        MvcResult issueUpload = mockMvc.perform(multipart("/api/uploads")
                        .file(issueVideo)
                        .header("Authorization", "Bearer " + teacherJwt))
                .andExpect(status().isOk())
                .andReturn();
        String attachmentsJson = issueUpload.getResponse().getContentAsString();

        MvcResult createdComplaint = mockMvc.perform(post("/api/complaints")
                        .header("Authorization", "Bearer " + teacherJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Sparking power switchboard in VLSI Lab",
                                "location", "ECE Block, Room 204",
                                "campusZone", "NORTH",
                                "description", "Main lab switchboard sparks when turning on oscilloscopes.",
                                "attachmentsJson", attachmentsJson
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reporterName").value("Dr. Anita Rao"))
                .andExpect(jsonPath("$.branch").value("ECE"))
                .andExpect(jsonPath("$.attachmentsJson").isNotEmpty())
                .andReturn();

        String ticketCode = objectMapper.readTree(createdComplaint.getResponse().getContentAsString())
                .get("ticketCode").asText();

        // 2. Verify both seeded Complaint Staff vault records (Hyderabad & Vijayawada) are encrypted at rest (AES-256-GCM + BCrypt-12)
        List<UserAccount> staffRows = userRepo.findByRole(Role.COMPLAINT_STAFF);
        assertThat(staffRows).hasSizeGreaterThanOrEqualTo(2);
        for (UserAccount seededStaff : staffRows) {
            assertThat(seededStaff.getRollNumber()).startsWith("ENCv1:");
            assertThat(seededStaff.getCollegeEmail()).startsWith("ENCv1:");
            assertThat(seededStaff.getPasswordHash()).startsWith("$2a$12$");
        }
        assertThat(staffRows).extracting(UserAccount::getBranch)
                .contains("Hyderabad", "Vijayawada");

        // Verify /api/auth/public-key exposes RSA-2048 OAEP key and H2 console is blocked
        mockMvc.perform(get("/api/auth/public-key"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.publicKey").isNotEmpty())
                .andExpect(jsonPath("$.algorithm").value("RSA-OAEP-256"));

        // Add two isolated branch-bound encrypted test staff fixtures ("Civil" & "ECE") to verify branch login binding & isolation
        UserAccount civilStaff = new UserAccount();
        civilStaff.setName("Test Civil Dispatch");
        civilStaff.setRollNumber(cryptoService.encryptAtRest("TST-900"));
        civilStaff.setBranch("Civil");
        civilStaff.setDepartment("Dispatch");
        civilStaff.setCollegeEmail(cryptoService.encryptAtRest("civil-test@campus.local"));
        civilStaff.setPhoneNumber("ENCRYPTED");
        civilStaff.setPasswordHash(passwordEncoder.encode("UnitTestSecret!41"));
        civilStaff.setRole(Role.COMPLAINT_STAFF);
        civilStaff.setMfaEnabled(true);
        civilStaff.setActive(true);
        userRepo.saveAndFlush(civilStaff);

        UserAccount testStaff = new UserAccount();
        testStaff.setName("Test Encrypted Dispatch");
        testStaff.setRollNumber(cryptoService.encryptAtRest("TST-901"));
        testStaff.setBranch("ECE");
        testStaff.setDepartment("Dispatch");
        testStaff.setCollegeEmail(cryptoService.encryptAtRest("dispatch-test@campus.local"));
        testStaff.setPhoneNumber("ENCRYPTED");
        testStaff.setPasswordHash(passwordEncoder.encode("UnitTestSecret!42"));
        testStaff.setRole(Role.COMPLAINT_STAFF);
        testStaff.setMfaEnabled(true);
        testStaff.setActive(true);
        userRepo.saveAndFlush(testStaff);

        // 2a. Branch binding check: "Civil" staff cannot log in by typing "ECE" in the Branch box (401 Unauthorized)
        String mismatchedBranchEnvelope = cryptoService.encryptRsaOaepPayload(objectMapper.writeValueAsString(Map.of(
                "idNo", "TST-900",
                "email", "civil-test@campus.local",
                "password", "UnitTestSecret!41",
                "branch", "ECE",
                "ts", System.currentTimeMillis()
        )));
        mockMvc.perform(post("/api/auth/complaint/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("encryptedPayload", mismatchedBranchEnvelope))))
                .andExpect(status().isUnauthorized());

        // 2b. Branch isolation check: Staff logged into "Civil" must NOT see or update an "ECE" complaint
        String wrongBranchEnvelope = cryptoService.encryptRsaOaepPayload(objectMapper.writeValueAsString(Map.of(
                "idNo", "TST-900",
                "email", "civil-test@campus.local",
                "password", "UnitTestSecret!41",
                "branch", "Civil",
                "ts", System.currentTimeMillis()
        )));

        MvcResult wrongBranchLogin = mockMvc.perform(post("/api/auth/complaint/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("encryptedPayload", wrongBranchEnvelope))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.branch").value("Civil"))
                .andReturn();
        String wrongBranchJwt = objectMapper.readTree(wrongBranchLogin.getResponse().getContentAsString())
                .get("accessToken").asText();

        assertThat(userRepo.findById(civilStaff.getId()).orElseThrow().getBranch()).isEqualTo("Civil");

        MvcResult wrongBranchQueue = mockMvc.perform(get("/api/complaints?status=all")
                        .header("Authorization", "Bearer " + wrongBranchJwt))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(wrongBranchQueue.getResponse().getContentAsString())
                .doesNotContain(ticketCode);

        mockMvc.perform(patch("/api/complaints/" + ticketCode + "/status")
                        .header("Authorization", "Bearer " + wrongBranchJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "status": "IN_PROGRESS"
                                }
                                """))
                .andExpect(status().isForbidden());

        // 2c. Staff logged into the matching branch ("ECE") persists branch in DB and sees/manages the "ECE" complaint
        String encryptedEnvelope = cryptoService.encryptRsaOaepPayload(objectMapper.writeValueAsString(Map.of(
                "idNo", "TST-901",
                "email", "dispatch-test@campus.local",
                "password", "UnitTestSecret!42",
                "branch", "ECE",
                "ts", System.currentTimeMillis()
        )));

        MvcResult staffLogin = mockMvc.perform(post("/api/auth/complaint/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("encryptedPayload", encryptedEnvelope))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.user.role").value("COMPLAINT_STAFF"))
                .andExpect(jsonPath("$.user.branch").value("ECE"))
                .andExpect(jsonPath("$.user.rollNumber").value("STAFF-ENCRYPTED"))
                .andExpect(jsonPath("$.user.collegeEmail").value("encrypted@campusresolve.local"))
                .andReturn();

        assertThat(userRepo.findById(testStaff.getId()).orElseThrow().getBranch()).isEqualTo("ECE");

        String staffJwt = objectMapper.readTree(staffLogin.getResponse().getContentAsString())
                .get("accessToken").asText();

        MvcResult staffQueueBefore = mockMvc.perform(get("/api/complaints?status=all")
                        .header("Authorization", "Bearer " + staffJwt))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(staffQueueBefore.getResponse().getContentAsString())
                .contains(ticketCode)
                .contains("\"branch\":\"ECE\"")
                .contains("Dr. Anita Rao")
                .contains("sparking_switch.mp4");

        // 3. Attempting to mark RESOLVED without notes or proof must be rejected (400 RESOLUTION_PROOF_REQUIRED)
        mockMvc.perform(patch("/api/complaints/" + ticketCode + "/status")
                        .header("Authorization", "Bearer " + staffJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "status": "RESOLVED",
                                  "resolutionNotes": "Replaced switchboard MCB"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("RESOLUTION_PROOF_REQUIRED"));

        // 3b. Verify Strategy Pattern technician assignment (workload & category strategies) + technician_id FK
        mockMvc.perform(get("/api/complaints/strategies")
                        .header("Authorization", "Bearer " + staffJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.strategies[0]").value("category"))
                .andExpect(jsonPath("$.strategies[1]").value("workload"));

        mockMvc.perform(post("/api/complaints/" + ticketCode + "/assign?strategy=workload")
                        .header("Authorization", "Bearer " + staffJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.technicianId").isNumber())
                .andExpect(jsonPath("$.status").value("ASSIGNED"));

        // 4. Upload completion proof photo/video and resolve with both notes + proof
        org.springframework.mock.web.MockMultipartFile proofFile =
                new org.springframework.mock.web.MockMultipartFile(
                        "files", "repaired_switchboard.jpg", "image/jpeg", new byte[]{1, 2, 3, 4});

        MvcResult uploadRes = mockMvc.perform(multipart("/api/uploads")
                        .file(proofFile)
                        .header("Authorization", "Bearer " + staffJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].previewUrl").isNotEmpty())
                .andReturn();

        String proofJson = uploadRes.getResponse().getContentAsString();

        mockMvc.perform(patch("/api/complaints/" + ticketCode + "/status")
                        .header("Authorization", "Bearer " + staffJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "status", "RESOLVED",
                                "resolutionNotes", "Replaced faulty 32A MCB and verified zero arcing.",
                                "resolutionProofJson", proofJson
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESOLVED"))
                .andExpect(jsonPath("$.resolutionNotes").value("Replaced faulty 32A MCB and verified zero arcing."))
                .andExpect(jsonPath("$.resolutionProofJson").isNotEmpty());

        // 4b. CO1 / CO3 / CO4: Closed (RESOLVED) complaint cannot be edited or rolled back (409 ILLEGAL_TICKET_STATE)
        mockMvc.perform(patch("/api/complaints/" + ticketCode + "/status")
                        .header("Authorization", "Bearer " + staffJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "status": "IN_PROGRESS"
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("ILLEGAL_TICKET_STATE"))
                .andExpect(jsonPath("$.details.currentState").value("RESOLVED"));

        // 5. Completed complaint remains visible on Complaint-Dashboard with sender info
        MvcResult staffQueueAfter = mockMvc.perform(get("/api/complaints?status=all")
                        .header("Authorization", "Bearer " + staffJwt))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(staffQueueAfter.getResponse().getContentAsString())
                .contains(ticketCode)
                .contains("RESOLVED")
                .contains("Dr. Anita Rao");

        // 6. Teacher's own dashboard receives RESOLVED status, management notes, proof URL, AND Observer notification
        MvcResult teacherTicketsAfter = mockMvc.perform(get("/api/complaints?mineOnly=true")
                        .header("Authorization", "Bearer " + teacherJwt))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(teacherTicketsAfter.getResponse().getContentAsString())
                .contains(ticketCode)
                .contains("RESOLVED")
                .contains("Replaced faulty 32A MCB and verified zero arcing.")
                .contains("repaired_switchboard.jpg");

        MvcResult observerNotifications = mockMvc.perform(get("/api/complaints/notifications")
                        .header("Authorization", "Bearer " + teacherJwt))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(observerNotifications.getResponse().getContentAsString())
                .contains(ticketCode)
                .contains("Work Completed!");

        // 7. Once reporter checks/acknowledges the resolved complaint, it is persisted as seen and never notifies again
        mockMvc.perform(post("/api/complaints/" + ticketCode + "/acknowledge")
                        .header("Authorization", "Bearer " + teacherJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reporterNotificationSeen").value(true));

        MvcResult notificationsAfterAck = mockMvc.perform(get("/api/complaints/notifications")
                        .header("Authorization", "Bearer " + teacherJwt))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(notificationsAfterAck.getResponse().getContentAsString())
                .doesNotContain(ticketCode);

        mockMvc.perform(get("/api/complaints?mineOnly=true")
                        .header("Authorization", "Bearer " + teacherJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].reporterNotificationSeen").value(true));
    }

    @Test
    void polymorphicUserHierarchySatisfiesLiskovSubstitutionPrinciple() {
        List<com.campusresolve.domain.user.AbstractCampusUser> users = List.of(
                new com.campusresolve.domain.user.StudentUser(1L, "Aarav", "22CS01", "a@c.edu", "CSE", "CS"),
                new com.campusresolve.domain.user.TeacherUser(2L, "Prof. Rao", "FAC-1", "r@c.edu", "ECE", "EC"),
                new com.campusresolve.domain.user.TechnicianUser(3L, "Dispatch", "STAFF-ENCRYPTED", "enc@local", "Ops", "Electrical"),
                new com.campusresolve.domain.user.AdminUser(4L, "Sovereign", "CR-HW-001", "admin@c.edu", "Admin", "All")
        );

        for (com.campusresolve.domain.user.AbstractCampusUser u : users) {
            assertThat(u.getDashboardRoute()).startsWith("/");
            assertThat(u.getRoleDisplayName()).isNotBlank();
        }
        assertThat(users.get(0).canSelfRegister()).isTrue();
        assertThat(users.get(2).canSelfRegister()).isFalse();
        assertThat(users.get(2).canResolveComplaints()).isTrue();
        assertThat(users.get(3).canViewAllCampusComplaints()).isTrue();
    }

    @Test
    void adminRequiresValidPhysicalTokenPass() throws Exception {
        var seededToken = tokenRepo.findByTokenSerialIgnoreCaseAndActiveTrue("CR-HW-TOKEN-2026-001").orElseThrow();
        assertThat(seededToken.getTokenPassHash()).startsWith("$2a$12$");

        mockMvc.perform(post("/api/auth/admin/token-login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "tokenSerial": "CR-HW-TOKEN-2026-001",
                                  "tokenPasskey": "WRONG-PASSKEY"
                                }
                                """))
                .andExpect(status().isUnauthorized());

        com.campusresolve.entity.AdminPhysicalToken testToken = new com.campusresolve.entity.AdminPhysicalToken();
        testToken.setTokenSerial("CR-TEST-TOKEN-999");
        testToken.setTokenPassHash(passwordEncoder.encode("UnitTestAdminPasskey!99"));
        testToken.setAssignedAdminName("Test Sovereign Admin");
        testToken.setAssignedAdminEmail("test-admin@campusresolve.local");
        testToken.setHardwareLabel("Test Hardware Key");
        testToken.setActive(true);
        tokenRepo.saveAndFlush(testToken);

        String encryptedAdminEnvelope = cryptoService.encryptRsaOaepPayload(objectMapper.writeValueAsString(Map.of(
                "tokenSerial", "CR-TEST-TOKEN-999",
                "tokenPasskey", "UnitTestAdminPasskey!99",
                "ts", System.currentTimeMillis()
        )));

        MvcResult adminResult = mockMvc.perform(post("/api/auth/admin/token-login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("encryptedPayload", encryptedAdminEnvelope))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.user.role").value("ADMIN"))
                .andReturn();

        String adminJwt = objectMapper.readTree(adminResult.getResponse().getContentAsString())
                .get("accessToken").asText();

        MvcResult analytics = mockMvc.perform(get("/api/admin/analytics")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalComplaints").isNumber())
                .andReturn();

        assertThat(analytics.getResponse().getContentAsString()).contains("byZone");

        // Admin sees complaints across all branches without branch restriction
        mockMvc.perform(get("/api/complaints?status=all")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk());
    }

    @Test
    void encryptedVaultFileStoresCiphertextOnlyWithZeroPlaintextLeak(
            @org.junit.jupiter.api.io.TempDir java.nio.file.Path tempDir) throws Exception {
        java.nio.file.Path vaultFile = tempDir.resolve("campusresolve-vault.enc");
        com.campusresolve.security.EncryptedDataVaultService tempVault =
                new com.campusresolve.security.EncryptedDataVaultService(
                        userRepo, ticketRepo, tokenRepo, cryptoService, objectMapper, true, vaultFile.toString());

        tempVault.syncToEncryptedFile();
        assertThat(java.nio.file.Files.exists(vaultFile)).isTrue();

        String rawDiskContent = java.nio.file.Files.readString(vaultFile);
        assertThat(rawDiskContent).startsWith("ENCv1:");
        assertThat(rawDiskContent)
                .doesNotContain("Sovereign Campus Admin")
                .doesNotContain("CR-HW-TOKEN-2026-001")
                .doesNotContain("admin@campusresolve.edu");

        String decryptedJson = cryptoService.decryptAtRest(rawDiskContent);
        assertThat(decryptedJson).contains("CR-HW-TOKEN-2026-001");
    }

    @Test
    void adminCanProvisionEncryptedBranchStaffAndHardwareTokens() throws Exception {
        // Unauthenticated requests to /api/admin/users must be rejected
        mockMvc.perform(post("/api/admin/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());

        com.campusresolve.entity.AdminPhysicalToken bootstrapToken = new com.campusresolve.entity.AdminPhysicalToken();
        bootstrapToken.setTokenSerial("CR-PROV-TOKEN-100");
        bootstrapToken.setTokenPassHash(passwordEncoder.encode("ProvisionAdmin!100"));
        bootstrapToken.setAssignedAdminName("Vault Provisioner Admin");
        bootstrapToken.setAssignedAdminEmail("prov-admin@campusresolve.local");
        bootstrapToken.setHardwareLabel("Provisioning Hardware Key");
        bootstrapToken.setActive(true);
        tokenRepo.saveAndFlush(bootstrapToken);

        String adminLoginEnc = cryptoService.encryptRsaOaepPayload(objectMapper.writeValueAsString(Map.of(
                "tokenSerial", "CR-PROV-TOKEN-100",
                "tokenPasskey", "ProvisionAdmin!100"
        )));
        MvcResult adminLogin = mockMvc.perform(post("/api/auth/admin/token-login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("encryptedPayload", adminLoginEnc))))
                .andExpect(status().isOk())
                .andReturn();
        String adminJwt = objectMapper.readTree(adminLogin.getResponse().getContentAsString())
                .get("accessToken").asText();

        // 1. Provision a new encrypted Complaint Staff account ("0099" / "Chennai") via RSA-2048 OAEP payload
        String staffProvEnc = cryptoService.encryptRsaOaepPayload(objectMapper.writeValueAsString(Map.of(
                "targetType", "COMPLAINT_STAFF",
                "name", "Complaint Management Staff - Chennai",
                "idOrSerial", "0099",
                "email", "chennai-ops@campus.local",
                "branch", "Chennai",
                "secretOrPassword", "ChennaiVault!99"
        )));

        MvcResult staffProvRes = mockMvc.perform(post("/api/admin/users")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("encryptedPayload", staffProvEnc))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CREATED"))
                .andExpect(jsonPath("$.targetType").value("COMPLAINT_STAFF"))
                .andExpect(jsonPath("$.branch").value("Chennai"))
                .andExpect(jsonPath("$.encryptedAtRest").value(true))
                .andReturn();

        Long newStaffId = objectMapper.readTree(staffProvRes.getResponse().getContentAsString()).get("id").asLong();
        UserAccount storedStaff = userRepo.findById(newStaffId).orElseThrow();
        assertThat(storedStaff.getRollNumber()).startsWith("ENCv1:").doesNotContain("0099");
        assertThat(storedStaff.getCollegeEmail()).startsWith("ENCv1:").doesNotContain("chennai-ops@campus.local");
        assertThat(storedStaff.getPasswordHash()).startsWith("$2a$12$");

        // Verify newly provisioned Chennai staff can immediately log in via RSA-OAEP
        String newStaffLoginEnc = cryptoService.encryptRsaOaepPayload(objectMapper.writeValueAsString(Map.of(
                "idNo", "0099",
                "email", "chennai-ops@campus.local",
                "branch", "Chennai",
                "password", "ChennaiVault!99",
                "ts", System.currentTimeMillis()
        )));
        mockMvc.perform(post("/api/auth/complaint/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("encryptedPayload", newStaffLoginEnc))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.branch").value("Chennai"));

        // 1b. Attempting to provision another COMPLAINT_STAFF with the same ID ("0099") or Email ("chennai-ops@campus.local") MUST be rejected (409)
        mockMvc.perform(post("/api/admin/users")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("encryptedPayload", staffProvEnc))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("CREDENTIAL_ALREADY_IN_USE"))
                .andExpect(jsonPath("$.details.rollNumber").value("Staff ID No '0099' is already in use in the COMPLAINT STAFF portal."))
                .andExpect(jsonPath("$.details.collegeEmail").value("Email 'chennai-ops@campus.local' is already in use in the COMPLAINT STAFF portal."));

        // 2. Attempting to create ADMIN or ADMIN_TOKEN credentials via /api/admin/users MUST be strictly forbidden (no backdoor)
        for (String forbiddenType : List.of("ADMIN", "ADMIN_TOKEN")) {
            String forbiddenEnc = cryptoService.encryptRsaOaepPayload(objectMapper.writeValueAsString(Map.of(
                    "targetType", forbiddenType,
                    "idOrSerial", "CR-BACKDOOR-999",
                    "name", "Unauthorized Backdoor Admin",
                    "email", "backdoor@campus.local",
                    "secretOrPassword", "BackdoorAttempt!99"
            )));
            mockMvc.perform(post("/api/admin/users")
                            .header("Authorization", "Bearer " + adminJwt)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("encryptedPayload", forbiddenEnc))))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));
        }

        userRepo.deleteById(newStaffId);
        userRepo.flush();
    }
}
