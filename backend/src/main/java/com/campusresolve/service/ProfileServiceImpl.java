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
        if (phoneNumber != null && !phoneNumber.isBlank()) {
            uniquenessValidator.validateForRole(user.getRole(), null, null, phoneNumber.trim(), user.getId());
            user.setPhoneNumber(phoneNumber.trim());
        }
        if (name != null && !name.isBlank()) user.setName(name.trim());
        if (branch != null && !branch.isBlank()) user.setBranch(branch.trim());
        if (department != null && !department.isBlank()) user.setDepartment(department.trim());
        UserAccount saved = userRepo.saveAndFlush(user);
        vaultService.syncToEncryptedFile();
        return UserSummary.fromEntity(saved);
    }
}
