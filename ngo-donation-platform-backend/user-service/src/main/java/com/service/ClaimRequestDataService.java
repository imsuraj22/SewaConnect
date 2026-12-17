package com.service;

import com.entity.ClaimRequestData;
import com.repository.ClaimRequestDataRepo;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Service
public class ClaimRequestDataService {
    private final ClaimRequestDataRepo claimRequestDataRepo;
    private final KafkaTemplate<String, Long> claimRequestApproveTemplate;

    public ClaimRequestDataService(
            ClaimRequestDataRepo claimRequestDataRepo,
            KafkaTemplate<String, Long> claimRequestApproveTemplate
    ) {
        this.claimRequestDataRepo = claimRequestDataRepo;
        this.claimRequestApproveTemplate = claimRequestApproveTemplate;
    }

    public void createClaimData(ClaimRequestData claimRequestData) {
        claimRequestDataRepo.save(claimRequestData);
    }

    public List<ClaimRequestData> listAll() {
        return claimRequestDataRepo.findAll();
    }

    public Optional<ClaimRequestData> findById(Long id) {
        return claimRequestDataRepo.findById(id);
    }

    public void upsertClaimData(ClaimRequestData incoming) {
        if (incoming.getId() == null || incoming.getId() <= 0) {
            return;
        }
        ClaimRequestData data = claimRequestDataRepo.findById(incoming.getId()).orElse(incoming);
        data.setId(incoming.getId());
        data.setDonationId(incoming.getDonationId());
        data.setNgoId(incoming.getNgoId());
        data.setStatus(incoming.getStatus());
        data.setCreatedAt(incoming.getCreatedAt());
        data.setUpdatedAt(incoming.getUpdatedAt());
        claimRequestDataRepo.save(data);
    }

    @Transactional
    public void approveClaim(Long id) {
        ClaimRequestData claim = claimRequestDataRepo.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Claim not found: " + id));
        claimRequestApproveTemplate.send("claim-request-approved", id);
        deleteByDonationId(claim.getDonationId());
    }

    public void deleteByDonationId(Long id) {
        claimRequestDataRepo.deleteByDonationId(id);
    }
}
