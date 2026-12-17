package com.service;

import com.dto.ClaimRequestDTO;
import com.entity.ClaimRequest;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

@Service
public class ClaimRequestListner {
    private final ClaimRequestService claimRequestService;
    private final KafkaTemplate<String, ClaimRequestDTO> claimAcceptTemplate;

    public ClaimRequestListner(
            ClaimRequestService claimRequestService,
            KafkaTemplate<String, ClaimRequestDTO> claimAcceptTemplate
    ) {
        this.claimRequestService = claimRequestService;
        this.claimAcceptTemplate = claimAcceptTemplate;
    }

    @KafkaListener(topics = "claim-create-request", groupId = "donation-service-group")
    public void claimRequest(ClaimRequestDTO claimRequestDTO) {
        if (claimRequestDTO == null || claimRequestDTO.getDonationId() <= 0 || claimRequestDTO.getNgoId() <= 0) {
            return;
        }
        ClaimRequest cr = new ClaimRequest();
        cr.setDonationId(claimRequestDTO.getDonationId());
        cr.setNgoId(claimRequestDTO.getNgoId());
        // Sets PENDING + AWAITING_DATES for items, and notifies donor (email + inbox)
        claimRequestService.createClaimRequestAndNotify(cr);
    }

    @KafkaListener(topics = "claim-request-approved", groupId = "donation-service-group")
    public void approvedClaim(Long id) {
        claimRequestService.approvedClaim(id);
        ClaimRequest claimRequest = claimRequestService.getClaimById(id);
        ClaimRequestDTO claimRequestDTO = new ClaimRequestDTO();
        claimRequestDTO.setId(claimRequest.getId());
        claimRequestDTO.setDonationId(claimRequest.getDonationId());
        claimRequestDTO.setStatus(claimRequest.getStatus().toString());
        claimRequestDTO.setNgoId(claimRequest.getNgoId());
        claimRequestDTO.setCreatedAt(claimRequest.getCreatedAt());
        claimRequestDTO.setUpdatedAt(claimRequest.getUpdatedAt());
        if (claimRequest.getPickupStatus() != null) {
            claimRequestDTO.setPickupStatus(claimRequest.getPickupStatus().name());
        }

        claimAcceptTemplate.send("claim-accepted-event", claimRequestDTO);
    }
}
