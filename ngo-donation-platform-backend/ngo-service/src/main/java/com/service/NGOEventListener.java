package com.service;

import com.dto.ClaimRequestDTO;
import com.entity.NGO;
import com.entity.NGOStatus;
import com.exceptions.EntityNotFoundException;
import com.repository.NGORepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;

@Service
public class NGOEventListener {

    private static final Logger log = LoggerFactory.getLogger(NGOEventListener.class);

    private final NGORepository ngoRepository;
    private final NGOService ngoService;

    public NGOEventListener(NGORepository ngoRepository, NGOService ngoService) {
        this.ngoRepository = ngoRepository;
        this.ngoService = ngoService;
    }

    @KafkaListener(topics = "ngo-status-events", groupId = "ngo-service-group")
    public void listen(String message) {
        String[] parts = message.split(":");
        String status = parts[0];
        Long ngoId = Long.parseLong(parts[1]);

        NGO ngo = ngoRepository.findById(ngoId)
                .orElseThrow(() -> new EntityNotFoundException("NGO not found"));

        ngo.setStatus(NGOStatus.valueOf(status));
        ngoRepository.save(ngo);
    }

    @KafkaListener(topics = "ngo-delete-approved", groupId = "donation-group")
    public void handleNGODeleteApproval(Long ngoId) {
        Long id = Long.valueOf(ngoId);
        ngoService.deleteById(id);
    }

    @KafkaListener(topics = "ngo-delete-rejected", groupId = "ngo-service-group")
    public void handleApproveNGO(Long ngoId) {
        System.out.println("NGO deletion rejected for id: " + ngoId);
    }

    @KafkaListener(topics = "claim-accepted-event", groupId = "ngo-service-group")
    public void handleApprovedClaim(ClaimRequestDTO claimRequestDTO) {
        // Money/bundle accepts — no item no-show impact
    }

    /** ITEM pickup no-show after collection grace — bump streak / maybe ban. */
    @KafkaListener(topics = "ngo-item-no-show", groupId = "ngo-service-group")
    public void handleItemNoShow(ClaimRequestDTO dto) {
        if (dto == null || dto.getNgoId() <= 0) {
            return;
        }
        try {
            ngoService.recordItemNoShow(dto.getNgoId(), dto.getId() > 0 ? dto.getId() : null);
            log.info("Recorded item no-show for NGO {} (claim {})", dto.getNgoId(), dto.getId());
        } catch (Exception ex) {
            log.error("Failed to record item no-show for NGO {}: {}", dto.getNgoId(), ex.getMessage());
        }
    }

    /** Successful OTP collection — reset consecutive no-show streak (ban uncleared). */
    @KafkaListener(topics = "pickup-collected", groupId = "ngo-service-group")
    public void handlePickupCollected(ClaimRequestDTO dto) {
        if (dto == null || dto.getNgoId() <= 0) {
            return;
        }
        try {
            ngoService.resetItemNoShowStreak(dto.getNgoId());
        } catch (Exception ex) {
            log.warn("Could not reset no-show streak for NGO {}: {}", dto.getNgoId(), ex.getMessage());
        }
    }
}
