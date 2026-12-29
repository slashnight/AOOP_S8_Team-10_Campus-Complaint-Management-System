package com.campusresolve.service;

import com.campusresolve.dto.AuthDtos.UserSummary;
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
    private final CredentialUniquenessValidator uniquenessValidator;

    public ProfileServiceImpl(
            UserAccountRepository userRepo,
            EncryptedDataVaultService vaultService,
            CredentialUniquenessValidator uniquenessValidator) {
        this.userRepo = userRepo;
        this.vaultService = vaultService;
        this.uniquenessValidator = uniquenessValidator;
    }

    @Override
    @Transactional(readOnly = true)
    public UserSummary getProfile(AuthenticatedUser auth) {
        UserAccount user = userRepo.findById(auth.userId())
                .orElseThrow(() -> new ResourceNotFoundException("User account not found."));
        return UserSummary.fromEntity(user);
    }

    @Override
    @Transactional
    public UserSummary updateProfile(AuthenticatedUser auth, String name, String branch, String department, String phoneNumber) {
        UserAccount user = userRepo.findById(auth.userId())
                .orElseThrow(() -> new ResourceNotFoundException("User account not found."));
        String candidateName = (name != null && !name.isBlank()) ? name.trim() : null;
        String candidatePhone = (phoneNumber != null && !phoneNumber.isBlank()) ? phoneNumber.trim() : null;
        if (candidateName != null || candidatePhone != null) {
            uniquenessValidator.validateForRole(user.getRole(), candidateName, null, null, candidatePhone, user.getId());
        }
        if (candidateName != null) user.setName(candidateName);
        if (candidatePhone != null) user.setPhoneNumber(candidatePhone);
        // Security: Lock branch assignment against self-service tampering (prevents branch-isolation bypass)
        if (branch != null && !branch.isBlank()) {
            String requestedBranch = branch.trim();
            String currentBranch = user.getBranch() != null ? user.getBranch().trim() : "";
            if (!requestedBranch.equalsIgnoreCase(currentBranch)) {
                throw new org.springframework.security.access.AccessDeniedException(
                        "Branch assignment cannot be modified directly. Contact Admin for branch transfers.");
            }
        }
        if (department != null && !department.isBlank()) user.setDepartment(department.trim());
        UserAccount saved = userRepo.saveAndFlush(user);
        vaultService.syncToEncryptedFile();
        return UserSummary.fromEntity(saved);
    }
}
