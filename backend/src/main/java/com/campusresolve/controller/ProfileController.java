package com.campusresolve.controller;

import com.campusresolve.dto.AuthDtos.UserSummary;
import com.campusresolve.entity.UserAccount;
import com.campusresolve.repository.UserAccountRepository;
import com.campusresolve.security.EncryptedDataVaultService;
import com.campusresolve.security.JwtAuthenticationFilter.AuthenticatedUser;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/profile")
public class ProfileController {

    private final UserAccountRepository userRepo;
    private final EncryptedDataVaultService vaultService;

    public ProfileController(UserAccountRepository userRepo, EncryptedDataVaultService vaultService) {
        this.userRepo = userRepo;
        this.vaultService = vaultService;
    }

    public record UpdateProfileRequest(String name, String branch, String department, String phoneNumber) {}

    @GetMapping("/me")
    public ResponseEntity<?> getProfile(@AuthenticationPrincipal AuthenticatedUser auth) {
        return userRepo.findById(auth.userId())
                .map(u -> ResponseEntity.ok((Object) toSummary(u)))
                .orElse(ResponseEntity.notFound().build());
    }

    @PutMapping("/me")
    public ResponseEntity<?> updateProfile(@AuthenticationPrincipal AuthenticatedUser auth,
                                           @RequestBody UpdateProfileRequest req) {
        return userRepo.findById(auth.userId())
                .map(u -> {
                    if (req.name() != null && !req.name().isBlank()) u.setName(req.name().trim());
                    if (req.branch() != null && !req.branch().isBlank()) u.setBranch(req.branch().trim());
                    if (req.department() != null && !req.department().isBlank()) u.setDepartment(req.department().trim());
                    if (req.phoneNumber() != null && !req.phoneNumber().isBlank()) u.setPhoneNumber(req.phoneNumber().trim());
                    UserAccount saved = userRepo.saveAndFlush(u);
                    vaultService.syncToEncryptedFile();
                    return ResponseEntity.ok((Object) Map.of(
                            "user", toSummary(saved),
                            "message", "Profile updated successfully."
                    ));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    private UserSummary toSummary(UserAccount u) {
        boolean isStaff = u.getRole() == com.campusresolve.entity.Role.COMPLAINT_STAFF;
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
