package com.campusresolve.repository;

import com.campusresolve.entity.AdminPhysicalToken;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface AdminPhysicalTokenRepository extends JpaRepository<AdminPhysicalToken, Long> {
    Optional<AdminPhysicalToken> findByTokenSerialIgnoreCaseAndActiveTrue(String tokenSerial);
}
