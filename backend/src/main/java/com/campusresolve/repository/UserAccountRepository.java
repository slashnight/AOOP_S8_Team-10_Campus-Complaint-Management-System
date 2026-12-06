package com.campusresolve.repository;

import com.campusresolve.entity.Role;
import com.campusresolve.entity.UserAccount;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface UserAccountRepository extends JpaRepository<UserAccount, Long> {
    List<UserAccount> findByRole(Role role);
    Optional<UserAccount> findByCollegeEmailIgnoreCase(String collegeEmail);
    Optional<UserAccount> findByCollegeEmailIgnoreCaseAndRole(String collegeEmail, Role role);
    Optional<UserAccount> findByRollNumberIgnoreCaseAndRole(String rollNumber, Role role);
    Optional<UserAccount> findByPhoneNumberAndRole(String phoneNumber, Role role);
}
