package com.repository;

import com.entity.EmailOtpVerification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface EmailOtpRepository extends JpaRepository<EmailOtpVerification, Long> {

    Optional<EmailOtpVerification> findTopByUserIdAndUsedFalseOrderByCreatedAtDesc(Long userId);

    List<EmailOtpVerification> findByUserIdAndUsedFalse(Long userId);

    @Modifying
    @Query("UPDATE EmailOtpVerification e SET e.used = true WHERE e.userId = :userId AND e.used = false")
    void markAllUnusedAsUsed(@Param("userId") Long userId);
}
