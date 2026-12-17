package com.service;

import com.dto.ClaimRequestDTO;
import com.dto.NGODto;
import com.dto.UserDTO;
import com.entity.ClaimRequestData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;

@Service
public class UserEventListener {

    private static final Logger log = LoggerFactory.getLogger(UserEventListener.class);

    private final UserService userService;
    private final ClaimRequestDataService claimRequestDataService;
    private final EmailService emailService;

    @Value("${app.frontend.base-url:http://localhost:3000}")
    private String frontendBaseUrl;

    public UserEventListener(
            UserService userService,
            ClaimRequestDataService claimRequestDataService,
            EmailService emailService
    ) {
        this.userService = userService;
        this.claimRequestDataService = claimRequestDataService;
        this.emailService = emailService;
    }

    @KafkaListener(topics = "user-delete-approved", groupId = "user-service-group")
    public void handleUserDeleteApproval(Long userId) {
        Long id = Long.valueOf(userId);
        userService.deleteById(id);
    }

    @KafkaListener(topics = "user-delete-rejected", groupId = "user-service-group")
    public void handleUserDeleteRejection(Long userId) {
        System.out.println("User deletion rejected for id: " + userId);
    }

    @KafkaListener(topics = "approve-claim-request", groupId = "user-service-group")
    public void handleClaimApproval(ClaimRequestDTO claimRequestDTO) {
        if (claimRequestDTO == null || claimRequestDTO.getId() <= 0) {
            return;
        }
        ClaimRequestData claimRequestData = fromDto(claimRequestDTO);
        claimRequestDataService.createClaimData(claimRequestData);
    }

    @KafkaListener(topics = "claim-status-changed", groupId = "user-service-group")
    public void handleClaimStatusChanged(ClaimRequestDTO claimRequestDTO) {
        if (claimRequestDTO == null || claimRequestDTO.getId() <= 0) {
            return;
        }
        claimRequestDataService.upsertClaimData(fromDto(claimRequestDTO));
    }

    @KafkaListener(topics = "claim-accepted-event", groupId = "user-service-group")
    public void handleClaimAccepted(ClaimRequestDTO claimRequestDTO) {
        if (claimRequestDTO == null || claimRequestDTO.getDonationId() <= 0) {
            return;
        }
        claimRequestDataService.deleteByDonationId(claimRequestDTO.getDonationId());
    }

    @KafkaListener(topics = "pickup-awaiting-dates", groupId = "user-service-group")
    public void handlePickupAwaitingDates(ClaimRequestDTO dto) {
        if (dto == null || dto.getDonorId() == null) {
            return;
        }
        String email = resolveEmail(dto.getDonorId());
        if (email == null) {
            log.warn("No donor email for pickup-awaiting-dates claim {}", dto.getId());
            return;
        }
        String url = frontendBaseUrl.replaceAll("/$", "")
                + "/my-donations/pickup/" + dto.getId();
        emailService.sendPickupDatesRequestEmail(
                email, dto.getId(), dto.getDonationId(), dto.getItemName(), dto.getNgoId(), url);
    }

    @KafkaListener(topics = "pickup-scheduled", groupId = "user-service-group")
    public void handlePickupScheduled(ClaimRequestDTO dto) {
        if (dto == null || dto.getDonorId() == null || dto.getScheduledPickupDate() == null) {
            return;
        }
        String email = resolveEmail(dto.getDonorId());
        if (email == null) {
            return;
        }
        emailService.sendPickupScheduledEmail(
                email,
                dto.getId(),
                dto.getItemName(),
                dto.getNgoId(),
                dto.getScheduledPickupDate().toString());
    }

    @KafkaListener(topics = "pickup-otp", groupId = "user-service-group")
    public void handlePickupOtp(ClaimRequestDTO dto) {
        if (dto == null || dto.getDonorId() == null || dto.getOtpCode() == null || dto.getOtpCode().isBlank()) {
            return;
        }
        String email = resolveEmail(dto.getDonorId());
        if (email == null) {
            log.warn("No donor email for pickup-otp claim {}", dto.getId());
            return;
        }
        String expires = dto.getPickupOtpExpiresAt() != null
                ? dto.getPickupOtpExpiresAt().toString().replace('T', ' ')
                : "soon";
        emailService.sendPickupOtpEmail(
                email,
                dto.getId(),
                dto.getItemName(),
                dto.getNgoId(),
                dto.getOtpCode(),
                expires);
        claimRequestDataService.upsertClaimData(fromDto(dto));
    }

    @KafkaListener(topics = "pickup-collected", groupId = "user-service-group")
    public void handlePickupCollected(ClaimRequestDTO dto) {
        if (dto == null || dto.getId() <= 0) {
            return;
        }
        // Do not upsert — claim-accepted-event removes the inbox mirror so the gift leaves open lists
        if (dto.getDonorId() == null) {
            return;
        }
        String email = resolveEmail(dto.getDonorId());
        if (email == null) {
            return;
        }
        emailService.sendPickupCollectedEmail(
                email, dto.getId(), dto.getItemName(), dto.getNgoId());
    }

    @KafkaListener(topics = "ngo-item-claim-banned", groupId = "user-service-group")
    public void handleNgoItemClaimBanned(NGODto dto) {
        if (dto == null || dto.getId() == null) {
            return;
        }
        String email = dto.getContactEmail();
        if (email == null || email.isBlank()) {
            if (dto.getUserId() != null) {
                email = resolveEmail(dto.getUserId());
            }
        }
        if (email == null || email.isBlank()) {
            log.warn("No email for item-claim ban notice NGO {}", dto.getId());
            return;
        }
        int streak = dto.getConsecutiveItemNoShowCount() > 0
                ? dto.getConsecutiveItemNoShowCount()
                : 2;
        emailService.sendItemClaimBanEmail(
                email,
                dto.getName(),
                dto.getId(),
                streak);
    }

    @KafkaListener(topics = {"pickup-dates-offered", "pickup-released"}, groupId = "user-service-group")
    public void handlePickupMirror(ClaimRequestDTO dto) {
        if (dto == null || dto.getId() <= 0) {
            return;
        }
        claimRequestDataService.upsertClaimData(fromDto(dto));
        log.info("Pickup event mirrored claimId={} pickupStatus={}", dto.getId(), dto.getPickupStatus());
    }

    private String resolveEmail(Long donorId) {
        try {
            UserDTO user = userService.getUserById(donorId);
            return user != null ? user.getEmail() : null;
        } catch (Exception ex) {
            log.warn("Could not resolve donor email for {}: {}", donorId, ex.getMessage());
            return null;
        }
    }

    private static ClaimRequestData fromDto(ClaimRequestDTO dto) {
        ClaimRequestData data = new ClaimRequestData();
        data.setId(dto.getId());
        data.setDonationId(dto.getDonationId());
        data.setNgoId(dto.getNgoId());
        data.setStatus(dto.getStatus());
        data.setCreatedAt(dto.getCreatedAt());
        data.setUpdatedAt(dto.getUpdatedAt());
        return data;
    }
}
