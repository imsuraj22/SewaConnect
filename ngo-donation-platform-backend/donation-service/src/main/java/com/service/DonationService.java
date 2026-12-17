package com.service;

import com.entity.ClaimRequest;
import com.entity.Donation;
import com.entity.DonationImage;
import com.entity.DonationStatus;
import com.entity.DonationType;
import com.entity.PaymentStatus;
import com.entity.PickupStatus;
import com.exceptions.EntityNotFoundException;
import com.repository.ClaimRequestRepository;
import com.repository.DonationImageRepo;
import com.repository.DonationRepository;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
public class DonationService {

    private final DonationRepository donationRepository;
    private final DonationImageRepo donationImageRepo;
    private final ClaimRequestRepository claimRequestRepository;
    private final ClaimRequestService claimRequestService;
    private final PaymentService paymentService;

    public DonationService(
            DonationRepository donationRepository,
            DonationImageRepo donationImageRepo,
            ClaimRequestRepository claimRequestRepository,
            ClaimRequestService claimRequestService,
            @Lazy PaymentService paymentService
    ) {
        this.donationRepository = donationRepository;
        this.donationImageRepo = donationImageRepo;
        this.claimRequestRepository = claimRequestRepository;
        this.claimRequestService = claimRequestService;
        this.paymentService = paymentService;
    }

    public Donation createDonation(Donation dto, MultipartFile[] images) throws IOException {
        Donation donation = new Donation();
        donation.setDonorId(dto.getDonorId());
        donation.setDonationType(dto.getDonationType());
        donation.setDonationStatus(
                dto.getDonationStatus() != null ? dto.getDonationStatus() : DonationStatus.PENDING);
        donation.setNgoId(dto.getNgoId());
        donation.setAmount(dto.getAmount());
        donation.setCurrency(dto.getCurrency());
        donation.setPackageId(dto.getPackageId());
        donation.setItemName(dto.getItemName());
        donation.setItemDescription(dto.getItemDescription());

        if (dto.getDonationType() == DonationType.ITEM) {
            donation.setPaymentStatus(PaymentStatus.NOT_REQUIRED);
        } else {
            donation.setPaymentStatus(PaymentStatus.UNPAID);
        }

        donation = donationRepository.save(donation);

        if (images != null) {
            for (MultipartFile file : images) {
                if (file == null || file.isEmpty()) {
                    continue;
                }
                DonationImage donationImage = new DonationImage();
                donationImage.setImageData(file.getBytes());
                donationImage.setDonation(donation);
                donationImageRepo.save(donationImage);
            }
        }

        return donationRepository.findById(donation.getId()).orElse(donation);
    }

    public Donation getDonationById(Long id) throws EntityNotFoundException {
        return donationRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Donation with id " + id + " not found"));
    }

    public List<Donation> getDonationsByDonor(Long donorId) {
        return donationRepository.findByDonorId(donorId);
    }

    /**
     * Donations for the NGO workspace: directed gifts to this NGO, plus open
     * (undirected) in-kind items that are not locked by another NGO's active pickup.
     */
    public List<Donation> getDonationsByNgo(Long ngoId) {
        Map<Long, Donation> byId = new LinkedHashMap<>();
        for (Donation d : donationRepository.findByNgoId(ngoId)) {
            byId.put(d.getId(), d);
        }
        for (Donation d : donationRepository.findOpenUndirectedItems(
                DonationType.ITEM, DonationStatus.PENDING)) {
            if (byId.containsKey(d.getId())) {
                continue;
            }
            if (isItemLockedByOtherNgo(d.getId(), ngoId)) {
                continue;
            }
            byId.put(d.getId(), d);
        }
        return new ArrayList<>(byId.values());
    }

    private boolean isItemLockedByOtherNgo(Long donationId, Long ngoId) {
        return claimRequestRepository.findByDonationId(donationId).stream()
                .anyMatch(c -> c.getStatus() == DonationStatus.PENDING
                        && isActivePickup(c)
                        && (ngoId == null || c.getNgoId() != ngoId));
    }

    private static boolean isActivePickup(ClaimRequest claim) {
        PickupStatus ps = claim.getPickupStatus();
        return ps == PickupStatus.AWAITING_DATES
                || ps == PickupStatus.DATES_OFFERED
                || ps == PickupStatus.SCHEDULED;
    }

    /**
     * Apply a donation lifecycle transition with side effects on open claims.
     *
     * <ul>
     *   <li>Donor: PENDING → WITHDRAWN</li>
     *   <li>NGO: PENDING → ACCEPTED or NOT_AVAILABLE (donation must target that NGO)</li>
     * </ul>
     */
    @Transactional
    public Donation updateDonationStatus(
            Long donationId,
            DonationStatus status,
            Long actorDonorId,
            Long actorNgoId,
            boolean admin
    ) throws EntityNotFoundException {
        Donation donation = getDonationById(donationId);
        DonationStatus current = donation.getDonationStatus();

        if (current != DonationStatus.PENDING) {
            throw new IllegalArgumentException(
                    "Only pending donations can change status (current: " + current + ")");
        }

        if (status == DonationStatus.WITHDRAWN) {
            if (!admin && (actorDonorId == null || !actorDonorId.equals(donation.getDonorId()))) {
                throw new IllegalArgumentException("Only the donor can withdraw this donation");
            }
            paymentService.cancelOpenPaymentIfNeeded(donation);
            // reload after payment cancel may have saved
            donation = getDonationById(donationId);
            donation.setDonationStatus(DonationStatus.WITHDRAWN);
            donationRepository.save(donation);
            closePendingClaims(donation.getId(), DonationStatus.NOT_AVAILABLE);
            return donation;
        }

        if (status == DonationStatus.ACCEPTED || status == DonationStatus.NOT_AVAILABLE) {
            if (!admin) {
                if (actorNgoId == null) {
                    throw new IllegalArgumentException("NGO id is required for this status change");
                }
                if (donation.getNgoId() == null || !donation.getNgoId().equals(actorNgoId)) {
                    throw new IllegalArgumentException(
                            "This donation is not directed to your organization");
                }
            }

            if (status == DonationStatus.ACCEPTED) {
                if (donation.getDonationType() == DonationType.ITEM) {
                    throw new IllegalArgumentException(
                            "In-kind items must be collected with pickup OTP verification, not accepted directly");
                }
                if (paymentService.requiresPayment(donation)
                        && donation.getPaymentStatus() != PaymentStatus.PAID) {
                    throw new IllegalArgumentException(
                            "Monetary donations must be paid before they can be accepted");
                }
                donation.setDonationStatus(DonationStatus.ACCEPTED);
                donation.setClaimed(true);
                if (actorNgoId != null) {
                    donation.setNgoId(actorNgoId);
                }
                donationRepository.save(donation);
                acceptNgoClaimAndCloseOthers(donation.getId(), donation.getNgoId());
            } else {
                donation.setDonationStatus(DonationStatus.NOT_AVAILABLE);
                donationRepository.save(donation);
                closePendingClaims(donation.getId(), DonationStatus.NOT_AVAILABLE);
            }
            return donation;
        }

        throw new IllegalArgumentException("Unsupported donation status transition: " + status);
    }

    private void closePendingClaims(Long donationId, DonationStatus newStatus) {
        List<ClaimRequest> claims = claimRequestRepository.findByDonationId(donationId);
        for (ClaimRequest claim : claims) {
            if (claim.getStatus() == DonationStatus.PENDING) {
                claim.setStatus(newStatus);
                releasePickupFields(claim);
                ClaimRequest saved = claimRequestRepository.save(claim);
                claimRequestService.notifyDonorInbox(saved);
            }
        }
    }

    private void acceptNgoClaimAndCloseOthers(Long donationId, Long ngoId) {
        List<ClaimRequest> claims = claimRequestRepository.findByDonationId(donationId);
        ClaimRequest accepted = null;
        for (ClaimRequest claim : claims) {
            if (claim.getStatus() != DonationStatus.PENDING) {
                continue;
            }
            if (ngoId != null && Objects.equals(claim.getNgoId(), ngoId)) {
                claim.setStatus(DonationStatus.ACCEPTED);
                accepted = claimRequestRepository.save(claim);
            } else {
                claim.setStatus(DonationStatus.NOT_AVAILABLE);
                releasePickupFields(claim);
                ClaimRequest saved = claimRequestRepository.save(claim);
                claimRequestService.notifyDonorInbox(saved);
            }
        }
        if (accepted != null) {
            claimRequestService.publishAcceptedEvent(accepted);
        }
    }

    private static void releasePickupFields(ClaimRequest claim) {
        if (claim.getPickupStatus() != null && claim.getPickupStatus() != PickupStatus.NONE) {
            claim.setPickupStatus(PickupStatus.RELEASED);
        }
        claim.setCollectionDeadline(null);
        claim.setPickupOtpCode(null);
        claim.setPickupOtpExpiresAt(null);
        claim.setPickupOtpIssuedAt(null);
    }

    @Transactional
    public void deleteDonation(Long donationId) {
        // Claims reference donationId without JPA cascade — remove them first
        claimRequestRepository.deleteByDonationId(donationId);
        donationRepository.deleteById(donationId);
    }

    /**
     * Donor may remove terminal / abandoned gifts from their list.
     * Blocks only unpaid-in-progress gifts that are still PAID (settled money stays until accepted/withdrawn path).
     */
    public void assertDonorMayDelete(Donation donation) {
        if (donation.getPaymentStatus() == PaymentStatus.PAID
                && donation.getDonationStatus() == DonationStatus.PENDING) {
            throw new IllegalArgumentException(
                    "Paid donations that are still pending cannot be deleted. Withdraw or wait for the NGO to accept.");
        }
    }
}
