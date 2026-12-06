package com.campusresolve.service.contracts;

import com.campusresolve.dto.AuthDtos.UserSummary;
import com.campusresolve.security.JwtAuthenticationFilter.AuthenticatedUser;

/**
 * Interface Segregation Principle (ISP) contract for authenticated profile management (CO2, CO3).
 */
public interface ProfileManagementService {
    UserSummary getProfile(AuthenticatedUser auth);
    UserSummary updateProfile(AuthenticatedUser auth, String name, String branch, String department, String phoneNumber);
}
