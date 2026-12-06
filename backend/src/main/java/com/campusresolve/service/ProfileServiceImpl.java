package com.campusresolve.service;

import com.campusresolve.dto.AuthDtos.UserSummary;
import com.campusresolve.entity.Role;
import com.campusresolve.entity.UserAccount;
import com.campusresolve.exception.ResourceNotFoundException;
import com.campusresolve.repository.UserAccountRepository;
import com.campusresolve.security.EncryptedDataVaultService;
import com.campusresolve.security.JwtAuthenticationFilter.AuthenticatedUser;
import com.campusresolve.service.contracts.ProfileManagementService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProfileServiceImpl implements ProfileManagementService {

    private final UserAccountRepository userRepo;
    private final EncryptedDataVaultService vaultService;

    public ProfileServiceImpl(UserAccountRepository userRepo, EncryptedDataVaultService vaultService) {
        this.userRepo = userRepo;
        this.vaultService = vaultService;
    }

    @Override
    @Transactional(readOnly = true)
    public UserSummary getProfile(AuthenticatedUser auth) {
        UserAccount user = userRepo.findById(auth.userId())
                .orElseThrow(() -> new ResourceNotFoundException("User account not found."));
        return toSummary(user);
    }

    @Override
    @Transactional
    public UserSummary updateProfile(AuthenticatedUser auth, String name, String branch, String department, String phoneNumber) {
        UserAccount user = userRepo.findById(auth.userId())
                .orElseThrow(() -> new ResourceNotFoundException("User account not found."));
        if (name != null && !name.isBlank()) user.setName(name.trim());
        if (branch != null && !branch.isBlank()) user.setBranch(branch.trim());
        if (department != null && !department.isBlank()) user.setDepartment(department.trim());
        if (phoneNumber != null && !phoneNumber.isBlank()) user.setPhoneNumber(phoneNumber.trim());
        UserAccount saved = userRepo.saveAndFlush(user);
        vaultService.syncToEncryptedFile();
        return toSummary(saved);
    }

    private UserSummary toSummary(UserAccount u) {
        boolean isStaff = u.getRole() == Role.COMPLAINT_STAFF;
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
