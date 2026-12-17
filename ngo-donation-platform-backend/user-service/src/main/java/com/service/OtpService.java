package com.service;

import com.entity.EmailOtpVerification;
import com.entity.User;
import com.repository.EmailOtpRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;

@Service
public class OtpService {

    private static final Duration OTP_TTL = Duration.ofMinutes(5);
    private static final Duration RESEND_COOLDOWN = Duration.ofMinutes(1);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final EmailOtpRepository emailOtpRepository;
    private final EmailService emailService;

    public OtpService(EmailOtpRepository emailOtpRepository, EmailService emailService) {
        this.emailOtpRepository = emailOtpRepository;
        this.emailService = emailService;
    }

    @Transactional
    public void issueOtp(User user) {
        emailOtpRepository.markAllUnusedAsUsed(user.getId());

        String code = generateSixDigitCode();
        LocalDateTime now = LocalDateTime.now();

        EmailOtpVerification record = new EmailOtpVerification();
        record.setUserId(user.getId());
        record.setOtpCode(code);
        record.setCreatedAt(now);
        record.setExpiresAt(now.plus(OTP_TTL));
        record.setUsed(false);
        emailOtpRepository.save(record);

        emailService.sendOtpEmail(user.getEmail(), code);
    }

    @Transactional
    public void resendOtp(User user) {
        EmailOtpVerification latest = emailOtpRepository
                .findTopByUserIdAndUsedFalseOrderByCreatedAtDesc(user.getId())
                .orElse(null);

        if (latest != null) {
            LocalDateTime nextAllowed = latest.getCreatedAt().plus(RESEND_COOLDOWN);
            if (LocalDateTime.now().isBefore(nextAllowed)) {
                long seconds = Duration.between(LocalDateTime.now(), nextAllowed).getSeconds();
                throw new IllegalStateException(
                        "Please wait " + Math.max(1, seconds) + " seconds before requesting a new code.");
            }
        }

        issueOtp(user);
    }

    public long secondsUntilResendAllowed(User user) {
        return emailOtpRepository
                .findTopByUserIdAndUsedFalseOrderByCreatedAtDesc(user.getId())
                .map(latest -> {
                    LocalDateTime nextAllowed = latest.getCreatedAt().plus(RESEND_COOLDOWN);
                    long seconds = Duration.between(LocalDateTime.now(), nextAllowed).getSeconds();
                    return Math.max(0, seconds);
                })
                .orElse(0L);
    }

    @Transactional
    public void verifyOtp(User user, String otp) {
        EmailOtpVerification latest = emailOtpRepository
                .findTopByUserIdAndUsedFalseOrderByCreatedAtDesc(user.getId())
                .orElseThrow(() -> new IllegalArgumentException("No active verification code. Request a new one."));

        if (latest.isUsed()) {
            throw new IllegalArgumentException("This verification code was already used.");
        }
        if (LocalDateTime.now().isAfter(latest.getExpiresAt())) {
            throw new IllegalArgumentException("Verification code expired. Request a new one.");
        }
        if (!latest.getOtpCode().equals(otp.trim())) {
            throw new IllegalArgumentException("Invalid verification code.");
        }

        latest.setUsed(true);
        emailOtpRepository.save(latest);
        emailOtpRepository.markAllUnusedAsUsed(user.getId());
    }

    private static String generateSixDigitCode() {
        int value = 100000 + RANDOM.nextInt(900000);
        return String.valueOf(value);
    }
}
