package com.service;

import com.dto.ClaimRequestDTO;
import com.entity.ClaimRequest;
import com.entity.Donation;
import com.entity.DonationStatus;
import com.entity.DonationType;
import com.entity.PaymentStatus;
import com.entity.PickupStatus;
import com.exceptions.AccessForbiddenException;
import com.exceptions.EntityNotFoundException;
import com.repository.ClaimRequestRepository;
import com.repository.DonationRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class ClaimRequestService {

    private final ClaimRequestRepository claimRequestRepository;
    private final DonationRepository donationRepository;
    private final KafkaTemplate<String, ClaimRequestDTO> claimRequestKafkaTemplate;
    private final NgoIdentityClient ngoIdentityClient;

    @Value("${app.pickup.donor-dates-days:3}")
    private int donorDatesDays;

    @Value("${app.pickup.ngo-select-days:3}")
    private int ngoSelectDays;

    @Value("${app.pickup.offer-window-days:30}")
    private int offerWindowDays;

    @Value("${app.pickup.otp-ttl-minutes:15}")
    private int otpTtlMinutes;

    @Value("${app.pickup.otp-resend-cooldown-seconds:60}")
    private int otpResendCooldownSeconds;

    @Value("${app.pickup.collection-grace-days:1}")
    private int collectionGraceDays;

    private static final SecureRandom OTP_RANDOM = new SecureRandom();

    public ClaimRequestService(
            ClaimRequestRepository claimRequestRepository,
            DonationRepository donationRepository,
            KafkaTemplate<String, ClaimRequestDTO> claimRequestKafkaTemplate,
            NgoIdentityClient ngoIdentityClient
    ) {
        this.claimRequestRepository = claimRequestRepository;
        this.donationRepository = donationRepository;
        this.claimRequestKafkaTemplate = claimRequestKafkaTemplate;
        this.ngoIdentityClient = ngoIdentityClient;
    }

    public ClaimRequest createClaimRequest(ClaimRequest claimRequest) {
        if (claimRequest.getDonationId() <= 0) {
            throw new IllegalArgumentException("donationId is required");
        }
        if (claimRequest.getNgoId() <= 0) {
            throw new IllegalArgumentException("ngoId is required");
        }

        Donation donation = donationRepository.findById(claimRequest.getDonationId())
                .orElseThrow(() -> new EntityNotFoundException(
                        "Donation with id " + claimRequest.getDonationId() + " not found"));

        if (donation.isClaimed() || donation.getDonationStatus() == DonationStatus.ACCEPTED) {
            throw new IllegalArgumentException("This donation has already been claimed");
        }
        if (donation.getDonationStatus() == DonationStatus.WITHDRAWN
                || donation.getDonationStatus() == DonationStatus.NOT_AVAILABLE) {
            throw new IllegalArgumentException("This donation is not available to claim");
        }
        if (donation.getNgoId() != null && donation.getNgoId() != claimRequest.getNgoId()) {
            throw new IllegalArgumentException("This donation is directed to a different organization");
        }
        if ((donation.getDonationType() == DonationType.DIRECT_MONETARY
                || donation.getDonationType() == DonationType.PACKAGE)
                && donation.getPaymentStatus() != PaymentStatus.PAID) {
            throw new IllegalArgumentException(
                    "Wait until the donor completes payment before claiming this donation");
        }

        // Only one active item pickup claim at a time
        if (donation.getDonationType() == DonationType.ITEM) {
            if (ngoIdentityClient.isItemClaimBanned(claimRequest.getNgoId())) {
                throw new IllegalArgumentException(
                        "This organization is blocked from claiming in-kind items after repeated pickup no-shows");
            }
            boolean locked = claimRequestRepository.findByDonationId(donation.getId()).stream()
                    .anyMatch(c -> c.getStatus() == DonationStatus.PENDING && isActivePickup(c));
            if (locked) {
                throw new IllegalArgumentException(
                        "Another organization already has an active pickup claim on this item");
            }
        }

        List<ClaimRequest> existing = claimRequestRepository.findByDonationIdAndNgoId(
                claimRequest.getDonationId(), claimRequest.getNgoId());
        boolean hasOpen = existing.stream().anyMatch(c ->
                c.getStatus() == DonationStatus.PENDING || c.getStatus() == DonationStatus.ACCEPTED);
        if (hasOpen) {
            throw new IllegalArgumentException("Your organization already has an open claim on this donation");
        }

        claimRequest.setStatus(DonationStatus.PENDING);
        if (donation.getDonationType() == DonationType.ITEM) {
            claimRequest.setPickupStatus(PickupStatus.AWAITING_DATES);
            claimRequest.setDonorDatesDeadline(LocalDateTime.now().plusDays(donorDatesDays));
        } else {
            claimRequest.setPickupStatus(PickupStatus.NONE);
        }
        return claimRequestRepository.save(claimRequest);
    }

    /** Persist claim and mirror it to user-service donor inbox via Kafka. */
    public ClaimRequest createClaimRequestAndNotify(ClaimRequest claimRequest) {
        ClaimRequest saved = createClaimRequest(claimRequest);
        ClaimRequestDTO dto = toDto(saved);
        claimRequestKafkaTemplate.send("approve-claim-request", dto);
        claimRequestKafkaTemplate.send("claim-status-changed", dto);
        if (saved.getPickupStatus() == PickupStatus.AWAITING_DATES) {
            claimRequestKafkaTemplate.send("pickup-awaiting-dates", dto);
        }
        return saved;
    }

    @Transactional
    public ClaimRequest offerPickupDates(Long claimId, Long donorId, List<LocalDate> dates)
            throws EntityNotFoundException {
        ClaimRequest claim = getClaimById(claimId);
        Donation donation = requireDonation(claim.getDonationId());
        if (donorId == null || !donorId.equals(donation.getDonorId())) {
            throw new AccessForbiddenException("Only the donor can offer pickup dates");
        }
        if (claim.getStatus() != DonationStatus.PENDING) {
            throw new IllegalArgumentException("Only pending claims can receive pickup dates");
        }
        if (donation.getDonationType() != DonationType.ITEM) {
            throw new IllegalArgumentException("Pickup dates apply only to in-kind item claims");
        }
        // Legacy ITEM claims may still be NONE — promote into the pickup flow
        if (claim.getPickupStatus() == null || claim.getPickupStatus() == PickupStatus.NONE) {
            claim.setPickupStatus(PickupStatus.AWAITING_DATES);
            if (claim.getDonorDatesDeadline() == null) {
                claim.setDonorDatesDeadline(LocalDateTime.now().plusDays(donorDatesDays));
            }
        }
        if (claim.getPickupStatus() != PickupStatus.AWAITING_DATES) {
            throw new IllegalArgumentException("This claim is not waiting for pickup dates");
        }

        List<LocalDate> normalized = validateOfferDates(dates);
        claim.setOfferedDate1(normalized.get(0));
        claim.setOfferedDate2(normalized.get(1));
        claim.setOfferedDate3(normalized.get(2));
        claim.setPickupStatus(PickupStatus.DATES_OFFERED);
        claim.setNgoSelectDeadline(LocalDateTime.now().plusDays(ngoSelectDays));
        claim.setDonorDatesDeadline(null);
        ClaimRequest saved = claimRequestRepository.save(claim);
        notifyDonorInbox(saved);
        claimRequestKafkaTemplate.send("pickup-dates-offered", toDto(saved));
        return saved;
    }

    @Transactional
    public ClaimRequest schedulePickup(Long claimId, Long ngoId, LocalDate scheduledDate)
            throws EntityNotFoundException {
        ClaimRequest claim = getClaimById(claimId);
        if (ngoId == null || claim.getNgoId() != ngoId) {
            throw new AccessForbiddenException("Only the claiming NGO can schedule pickup");
        }
        if (claim.getStatus() != DonationStatus.PENDING) {
            throw new IllegalArgumentException("Only pending claims can be scheduled");
        }
        if (claim.getPickupStatus() != PickupStatus.DATES_OFFERED) {
            throw new IllegalArgumentException("Donor has not offered pickup dates yet");
        }
        if (scheduledDate == null) {
            throw new IllegalArgumentException("scheduledDate is required");
        }
        Set<LocalDate> offered = new HashSet<>();
        if (claim.getOfferedDate1() != null) offered.add(claim.getOfferedDate1());
        if (claim.getOfferedDate2() != null) offered.add(claim.getOfferedDate2());
        if (claim.getOfferedDate3() != null) offered.add(claim.getOfferedDate3());
        if (offered.isEmpty() || !offered.contains(scheduledDate)) {
            throw new IllegalArgumentException("Scheduled date must be one of the donor's three offered dates");
        }

        claim.setScheduledPickupDate(scheduledDate);
        claim.setPickupStatus(PickupStatus.SCHEDULED);
        claim.setNgoSelectDeadline(null);
        claim.setCollectionDeadline(
                scheduledDate.plusDays(collectionGraceDays).atTime(LocalTime.of(23, 59, 59)));
        clearPickupOtp(claim);
        ClaimRequest saved = claimRequestRepository.save(claim);
        notifyDonorInbox(saved);
        claimRequestKafkaTemplate.send("pickup-scheduled", toDto(saved));
        return saved;
    }

    /**
     * NGO generates a one-time pickup OTP (emailed to donor). Code is never returned in the entity JSON.
     */
    @Transactional
    public ClaimRequest generatePickupOtp(Long claimId, Long ngoId) throws EntityNotFoundException {
        ClaimRequest claim = getClaimById(claimId);
        if (ngoId == null || claim.getNgoId() != ngoId) {
            throw new AccessForbiddenException("Only the claiming NGO can generate a pickup OTP");
        }
        if (claim.getStatus() != DonationStatus.PENDING) {
            throw new IllegalArgumentException("Only pending claims can generate a pickup OTP");
        }
        if (claim.getPickupStatus() != PickupStatus.SCHEDULED) {
            throw new IllegalArgumentException("Pickup must be scheduled before generating an OTP");
        }
        // Backfill grace deadline for claims scheduled before Task 2
        if (claim.getCollectionDeadline() == null) {
            claim.setCollectionDeadline(resolveCollectionDeadline(claim));
        }
        LocalDateTime collectionDeadline = resolveCollectionDeadline(claim);
        if (collectionDeadline != null && LocalDateTime.now().isAfter(collectionDeadline)) {
            throw new IllegalArgumentException(
                    "Collection grace period ended. This claim will be released as a no-show.");
        }

        expireStalePickupOtp(claim);

        LocalDateTime now = LocalDateTime.now();
        if (claim.getPickupOtpIssuedAt() != null) {
            LocalDateTime nextAllowed = claim.getPickupOtpIssuedAt().plusSeconds(otpResendCooldownSeconds);
            if (now.isBefore(nextAllowed)) {
                long seconds = java.time.Duration.between(now, nextAllowed).getSeconds();
                throw new IllegalStateException(
                        "Please wait " + Math.max(1, seconds) + " seconds before requesting a new OTP.");
            }
        }

        String code = generateSixDigitCode();
        claim.setPickupOtpCode(code);
        claim.setPickupOtpIssuedAt(now);
        claim.setPickupOtpExpiresAt(now.plusMinutes(otpTtlMinutes));
        ClaimRequest saved = claimRequestRepository.save(claim);

        ClaimRequestDTO dto = toDto(saved);
        dto.setOtpCode(code);
        claimRequestKafkaTemplate.send("pickup-otp", dto);
        notifyDonorInbox(saved);
        return saved;
    }

    /**
     * NGO enters the donor's OTP → mark Collected and accept the item donation (hides from other NGOs).
     */
    @Transactional
    public ClaimRequest verifyPickupOtp(Long claimId, Long ngoId, String otp)
            throws EntityNotFoundException {
        ClaimRequest claim = getClaimById(claimId);
        if (ngoId == null || claim.getNgoId() != ngoId) {
            throw new AccessForbiddenException("Only the claiming NGO can verify the pickup OTP");
        }
        if (claim.getStatus() != DonationStatus.PENDING) {
            throw new IllegalArgumentException("Only pending claims can be collected");
        }
        if (claim.getPickupStatus() != PickupStatus.SCHEDULED) {
            throw new IllegalArgumentException("Pickup is not awaiting OTP verification");
        }
        LocalDateTime collectionDeadline = resolveCollectionDeadline(claim);
        if (collectionDeadline != null && LocalDateTime.now().isAfter(collectionDeadline)) {
            throw new IllegalArgumentException(
                    "Collection grace period ended. This claim will be released as a no-show.");
        }
        if (claim.getPickupOtpCode() == null || claim.getPickupOtpCode().isBlank()) {
            throw new IllegalArgumentException("No active pickup OTP. Generate one first.");
        }
        if (claim.getPickupOtpExpiresAt() == null
                || LocalDateTime.now().isAfter(claim.getPickupOtpExpiresAt())) {
            expireStalePickupOtp(claim);
            claimRequestRepository.save(claim);
            throw new IllegalArgumentException("Pickup OTP expired. Generate a new one.");
        }
        String normalized = normalizeOtp(otp);
        if (normalized.length() != 6) {
            throw new IllegalArgumentException("Pickup OTP must be 6 digits");
        }
        if (!claim.getPickupOtpCode().equals(normalized)) {
            throw new IllegalArgumentException("Invalid pickup OTP");
        }

        clearPickupOtp(claim);
        claim.setPickupStatus(PickupStatus.COLLECTED);
        claim.setCollectionDeadline(null);
        claimRequestRepository.save(claim);

        acceptClaim(claim);
        ClaimRequest saved = getClaimById(claimId);
        // Email first, then claim-accepted-event clears donor inbox mirror (avoid re-upsert race)
        claimRequestKafkaTemplate.send("pickup-collected", toDto(saved));
        publishAcceptedEvent(saved);
        return saved;
    }

    @Transactional
    public int releaseExpiredPickups() {
        LocalDateTime now = LocalDateTime.now();
        int released = 0;
        List<ClaimRequest> pending = claimRequestRepository.findByStatus(DonationStatus.PENDING);
        for (ClaimRequest claim : pending) {
            boolean expireDonor = claim.getPickupStatus() == PickupStatus.AWAITING_DATES
                    && claim.getDonorDatesDeadline() != null
                    && claim.getDonorDatesDeadline().isBefore(now);
            boolean expireNgo = claim.getPickupStatus() == PickupStatus.DATES_OFFERED
                    && claim.getNgoSelectDeadline() != null
                    && claim.getNgoSelectDeadline().isBefore(now);
            LocalDateTime noShowDeadline = claim.getPickupStatus() == PickupStatus.SCHEDULED
                    ? resolveCollectionDeadline(claim)
                    : null;
            boolean expireNoShow = noShowDeadline != null && noShowDeadline.isBefore(now);
            if (expireDonor || expireNgo || expireNoShow) {
                String reason;
                if (expireNoShow) {
                    reason = "No-show: pickup OTP was not verified before the collection grace ended";
                } else if (expireDonor) {
                    reason = "Donor did not offer pickup dates in time";
                } else {
                    reason = "NGO did not select a pickup date in time";
                }
                releaseClaim(claim, reason, expireNoShow);
                released++;
            }
        }
        return released;
    }

    public void notifyDonorInbox(ClaimRequest saved) {
        // Updates only — new claims use createClaimRequestAndNotify (approve-claim-request once)
        claimRequestKafkaTemplate.send("claim-status-changed", toDto(saved));
    }

    public List<ClaimRequest> getAllClaims() {
        return claimRequestRepository.findAll();
    }

    public List<ClaimRequest> getClaimsByDonationId(Long donationId) {
        return claimRequestRepository.findByDonationId(donationId);
    }

    public List<ClaimRequest> getClaimsByNgoId(Long ngoId) {
        return claimRequestRepository.findByNgoId(ngoId);
    }

    public List<ClaimRequest> getClaimsByDonorId(Long donorId) {
        List<Donation> donations = donationRepository.findByDonorId(donorId);
        List<ClaimRequest> claims = new ArrayList<>();
        for (Donation donation : donations) {
            claims.addAll(claimRequestRepository.findByDonationId(donation.getId()));
        }
        return claims;
    }

    @Transactional
    public ClaimRequest updateClaimStatus(Long id, DonationStatus status) throws EntityNotFoundException {
        ClaimRequest claim = claimRequestRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("ClaimRequest with id " + id + " not found"));

        // In-kind items always use pickup scheduling (+ OTP in Task 2), never instant accept
        if (status == DonationStatus.ACCEPTED) {
            Donation donation = requireDonation(claim.getDonationId());
            if (donation.getDonationType() == DonationType.ITEM || isActivePickup(claim)) {
                throw new IllegalArgumentException(
                        "In-kind claims use pickup scheduling. Offer dates / wait for collection verification.");
            }
            acceptClaim(claim);
            ClaimRequest saved = getClaimById(id);
            publishAcceptedEvent(saved);
            return saved;
        }

        if (status == DonationStatus.NOT_AVAILABLE || status == DonationStatus.WITHDRAWN) {
            if (claim.getStatus() != DonationStatus.PENDING) {
                throw new IllegalArgumentException("Only pending claims can be declined");
            }
            boolean wasPickup = isActivePickup(claim)
                    || claim.getPickupStatus() == PickupStatus.RELEASED;
            claim.setStatus(status);
            if (claim.getPickupStatus() != null && claim.getPickupStatus() != PickupStatus.NONE) {
                claim.setPickupStatus(PickupStatus.RELEASED);
            }
            claim.setCollectionDeadline(null);
            clearPickupOtp(claim);
            ClaimRequest saved = claimRequestRepository.save(claim);
            notifyDonorInbox(saved);
            if (wasPickup || saved.getPickupStatus() == PickupStatus.RELEASED) {
                claimRequestKafkaTemplate.send("pickup-released", toDto(saved));
            }
            return saved;
        }

        throw new IllegalArgumentException("Unsupported claim status transition: " + status);
    }

    public ClaimRequest withdrawClaim(Long id, Long ngoId) throws EntityNotFoundException {
        ClaimRequest claim = claimRequestRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("ClaimRequest with id " + id + " not found"));

        if (claim.getNgoId() != ngoId) {
            throw new IllegalArgumentException("NGO is not allowed to withdraw this claim");
        }
        if (claim.getStatus() != DonationStatus.PENDING) {
            throw new IllegalArgumentException("Only pending claims can be withdrawn");
        }

        claim.setStatus(DonationStatus.WITHDRAWN);
        if (claim.getPickupStatus() != null && claim.getPickupStatus() != PickupStatus.NONE) {
            claim.setPickupStatus(PickupStatus.RELEASED);
        }
        claim.setCollectionDeadline(null);
        clearPickupOtp(claim);
        ClaimRequest saved = claimRequestRepository.save(claim);
        notifyDonorInbox(saved);
        claimRequestKafkaTemplate.send("pickup-released", toDto(saved));
        return saved;
    }

    public void publishAcceptedEvent(ClaimRequest claim) {
        ClaimRequestDTO dto = toDto(claim);
        claimRequestKafkaTemplate.send("claim-accepted-event", dto);
    }

    private void releaseClaim(ClaimRequest claim, String reason, boolean itemNoShow) {
        claim.setStatus(DonationStatus.WITHDRAWN);
        claim.setPickupStatus(PickupStatus.RELEASED);
        claim.setDonorDatesDeadline(null);
        claim.setNgoSelectDeadline(null);
        claim.setCollectionDeadline(null);
        clearPickupOtp(claim);
        ClaimRequest saved = claimRequestRepository.save(claim);
        notifyDonorInbox(saved);
        ClaimRequestDTO dto = toDto(saved);
        dto.setItemName(reason);
        claimRequestKafkaTemplate.send("pickup-released", dto);
        if (itemNoShow) {
            // NGO-service increments consecutive no-show streak / may ban ITEM claims
            claimRequestKafkaTemplate.send("ngo-item-no-show", toDto(saved));
        }
    }

    private List<LocalDate> validateOfferDates(List<LocalDate> dates) {
        if (dates == null || dates.size() != 3) {
            throw new IllegalArgumentException("Exactly 3 pickup dates are required");
        }
        LocalDate min = LocalDate.now().plusDays(1);
        LocalDate max = LocalDate.now().plusDays(offerWindowDays);
        Set<LocalDate> unique = new HashSet<>();
        List<LocalDate> ordered = new ArrayList<>();
        for (LocalDate d : dates) {
            if (d == null) {
                throw new IllegalArgumentException("Pickup dates cannot be empty");
            }
            if (d.isBefore(min) || d.isAfter(max)) {
                throw new IllegalArgumentException(
                        "Each date must be between " + min + " and " + max + " (next " + offerWindowDays + " days)");
            }
            if (!unique.add(d)) {
                throw new IllegalArgumentException("Pickup dates must be three different days");
            }
            ordered.add(d);
        }
        ordered.sort(LocalDate::compareTo);
        return ordered;
    }

    private static boolean isActivePickup(ClaimRequest claim) {
        PickupStatus ps = claim.getPickupStatus();
        return ps == PickupStatus.AWAITING_DATES
                || ps == PickupStatus.DATES_OFFERED
                || ps == PickupStatus.SCHEDULED;
    }

    private LocalDateTime resolveCollectionDeadline(ClaimRequest claim) {
        if (claim.getCollectionDeadline() != null) {
            return claim.getCollectionDeadline();
        }
        if (claim.getScheduledPickupDate() != null) {
            return claim.getScheduledPickupDate()
                    .plusDays(collectionGraceDays)
                    .atTime(LocalTime.of(23, 59, 59));
        }
        return null;
    }

    private static void clearPickupOtp(ClaimRequest claim) {
        claim.setPickupOtpCode(null);
        claim.setPickupOtpExpiresAt(null);
        claim.setPickupOtpIssuedAt(null);
    }

    /** Drop expired code/expiry but keep issuedAt so resend cooldown still applies. */
    private static void expireStalePickupOtp(ClaimRequest claim) {
        if (claim.getPickupOtpExpiresAt() != null
                && LocalDateTime.now().isAfter(claim.getPickupOtpExpiresAt())) {
            claim.setPickupOtpCode(null);
            claim.setPickupOtpExpiresAt(null);
        }
    }

    private static String normalizeOtp(String otp) {
        if (otp == null) {
            return "";
        }
        return otp.replaceAll("\\D", "");
    }

    private static String generateSixDigitCode() {
        return String.valueOf(100000 + OTP_RANDOM.nextInt(900000));
    }

    private ClaimRequestDTO toDto(ClaimRequest saved) {
        ClaimRequestDTO dto = new ClaimRequestDTO();
        dto.setId(saved.getId());
        dto.setDonationId(saved.getDonationId());
        dto.setNgoId(saved.getNgoId());
        dto.setStatus(saved.getStatus() != null ? saved.getStatus().name() : null);
        dto.setPickupStatus(saved.getPickupStatus() != null ? saved.getPickupStatus().name() : null);
        dto.setOfferedDate1(saved.getOfferedDate1());
        dto.setOfferedDate2(saved.getOfferedDate2());
        dto.setOfferedDate3(saved.getOfferedDate3());
        dto.setScheduledPickupDate(saved.getScheduledPickupDate());
        dto.setDonorDatesDeadline(saved.getDonorDatesDeadline());
        dto.setNgoSelectDeadline(saved.getNgoSelectDeadline());
        dto.setCollectionDeadline(saved.getCollectionDeadline());
        dto.setPickupOtpExpiresAt(saved.getPickupOtpExpiresAt());
        dto.setCreatedAt(saved.getCreatedAt());
        dto.setUpdatedAt(saved.getUpdatedAt());
        donationRepository.findById(saved.getDonationId()).ifPresent(d -> {
            dto.setDonorId(d.getDonorId());
            dto.setItemName(d.getItemName());
        });
        return dto;
    }

    private Donation requireDonation(Long id) throws EntityNotFoundException {
        return donationRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Donation with id " + id + " not found"));
    }

    public void deleteClaim(Long id) {
        claimRequestRepository.deleteById(id);
    }

    @Transactional
    public void approvedClaim(Long id) {
        ClaimRequest claimRequest = claimRequestRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("ClaimRequest with id " + id + " not found"));
        acceptClaim(claimRequest);
    }

    private void acceptClaim(ClaimRequest claim) {
        if (claim.getStatus() == DonationStatus.ACCEPTED) {
            return;
        }
        if (claim.getStatus() != DonationStatus.PENDING) {
            throw new IllegalArgumentException("Only pending claims can be accepted");
        }

        Donation donation = donationRepository.findById(claim.getDonationId())
                .orElseThrow(() -> new EntityNotFoundException(
                        "Donation with id " + claim.getDonationId() + " not found"));

        if (donation.isClaimed() || donation.getDonationStatus() == DonationStatus.ACCEPTED) {
            throw new IllegalArgumentException("This donation has already been claimed");
        }
        if (donation.getDonationStatus() == DonationStatus.WITHDRAWN
                || donation.getDonationStatus() == DonationStatus.NOT_AVAILABLE) {
            throw new IllegalArgumentException(
                    "This donation is " + donation.getDonationStatus() + " and cannot be accepted");
        }
        if ((donation.getDonationType() == DonationType.DIRECT_MONETARY
                || donation.getDonationType() == DonationType.PACKAGE)
                && donation.getPaymentStatus() != PaymentStatus.PAID) {
            throw new IllegalArgumentException(
                    "Monetary donations must be paid before a claim can be accepted");
        }
        if (donation.getDonationType() == DonationType.ITEM
                && claim.getPickupStatus() != PickupStatus.COLLECTED) {
            throw new IllegalArgumentException(
                    "In-kind items are accepted after pickup OTP verification, not by claim accept");
        }

        claim.setStatus(DonationStatus.ACCEPTED);
        claimRequestRepository.save(claim);

        donation.setDonationStatus(DonationStatus.ACCEPTED);
        donation.setClaimed(true);
        donation.setNgoId(claim.getNgoId());
        donationRepository.save(donation);

        List<ClaimRequest> otherClaims = claimRequestRepository.findByDonationId(claim.getDonationId());
        for (ClaimRequest other : otherClaims) {
            if (other.getId() != claim.getId() && other.getStatus() == DonationStatus.PENDING) {
                other.setStatus(DonationStatus.NOT_AVAILABLE);
                if (other.getPickupStatus() != null && other.getPickupStatus() != PickupStatus.NONE) {
                    other.setPickupStatus(PickupStatus.RELEASED);
                }
                other.setCollectionDeadline(null);
                clearPickupOtp(other);
                ClaimRequest savedOther = claimRequestRepository.save(other);
                notifyDonorInbox(savedOther);
            }
        }
    }

    public void rejectClaim(Long donationId, Long approvedClaim) {
        List<ClaimRequest> claims = claimRequestRepository.findByDonationId(donationId);
        for (ClaimRequest claim : claims) {
            if (claim.getId() != approvedClaim) {
                claim.setStatus(DonationStatus.NOT_AVAILABLE);
                claimRequestRepository.save(claim);
            }
        }
    }

    public ClaimRequest getClaimById(Long id) throws EntityNotFoundException {
        return claimRequestRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("ClaimRequest with id " + id + " not found"));
    }
}
