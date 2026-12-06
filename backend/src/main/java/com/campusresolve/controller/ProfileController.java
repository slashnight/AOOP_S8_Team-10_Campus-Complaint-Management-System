package com.campusresolve.controller;

import com.campusresolve.dto.AuthDtos.UserSummary;
import com.campusresolve.security.JwtAuthenticationFilter.AuthenticatedUser;
import com.campusresolve.service.contracts.ProfileManagementService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Thin Profile REST Controller depending on ProfileManagementService interface (SRP + ISP + DIP).
 */
@RestController
@RequestMapping("/api/profile")
public class ProfileController {

    private final ProfileManagementService profileService;

    public ProfileController(ProfileManagementService profileService) {
        this.profileService = profileService;
    }

    public record UpdateProfileRequest(String name, String branch, String department, String phoneNumber) {}

    @GetMapping("/me")
    public ResponseEntity<UserSummary> getProfile(@AuthenticationPrincipal AuthenticatedUser auth) {
        return ResponseEntity.ok(profileService.getProfile(auth));
    }

    @PutMapping("/me")
    public ResponseEntity<Map<String, Object>> updateProfile(
            @AuthenticationPrincipal AuthenticatedUser auth,
            @RequestBody UpdateProfileRequest req) {
        UserSummary updated = profileService.updateProfile(
                auth, req.name(), req.branch(), req.department(), req.phoneNumber());
        return ResponseEntity.ok(Map.of(
                "user", updated,
                "message", "Profile updated successfully."
        ));
    }
}
