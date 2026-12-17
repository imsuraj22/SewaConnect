package com.controller;

import com.dto.OfferPickupDatesRequest;
import com.dto.SchedulePickupRequest;
import com.dto.VerifyPickupOtpRequest;
import com.entity.ClaimRequest;
import com.entity.Donation;
import com.entity.DonationStatus;
import com.exceptions.EntityNotFoundException;
import com.ngo.security.JwtUserPrincipal;
import com.service.ClaimRequestService;
import com.service.DonationService;
import com.service.NgoIdentityClient;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/claims")
public class ClaimRequestController {

    private final ClaimRequestService claimRequestService;
    private final DonationService donationService;
    private final NgoIdentityClient ngoIdentityClient;

    public ClaimRequestController(
            ClaimRequestService claimRequestService,
            DonationService donationService,
            NgoIdentityClient ngoIdentityClient
    ) {
        this.claimRequestService = claimRequestService;
        this.donationService = donationService;
        this.ngoIdentityClient = ngoIdentityClient;
    }

    private static boolean isAdmin(JwtUserPrincipal principal) {
        return principal.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }

    private static boolean isNgo(JwtUserPrincipal principal) {
        return principal.getAuthorities().stream()
                .anyMatch(a -> "ROLE_NGO".equals(a.getAuthority()));
    }

    /** Create a claim — NGO role only. ngoId must be supplied by the trusted NGO-service caller. */
    @PostMapping
    public ResponseEntity<ClaimRequest> createClaim(
            @RequestBody ClaimRequest claimRequest,
            @AuthenticationPrincipal JwtUserPrincipal principal
    ) {
        if (principal == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (!isNgo(principal) && !isAdmin(principal)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(claimRequestService.createClaimRequestAndNotify(claimRequest));
    }

    @GetMapping
    public ResponseEntity<List<ClaimRequest>> getAllClaims(
            @AuthenticationPrincipal JwtUserPrincipal principal
    ) {
        if (principal == null || !isAdmin(principal)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(claimRequestService.getAllClaims());
    }

    @GetMapping("/donation/{donationId}")
    public ResponseEntity<List<ClaimRequest>> getClaimsByDonation(
            @PathVariable Long donationId,
            @AuthenticationPrincipal JwtUserPrincipal principal
    ) throws EntityNotFoundException {
        if (principal == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        Donation donation = donationService.getDonationById(donationId);
        if (!isAdmin(principal) && !principal.getId().equals(donation.getDonorId()) && !isNgo(principal)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(claimRequestService.getClaimsByDonationId(donationId));
    }

    @GetMapping("/ngo/{ngoId}")
    public ResponseEntity<List<ClaimRequest>> getClaimsByNgo(
            @PathVariable Long ngoId,
            @AuthenticationPrincipal JwtUserPrincipal principal
    ) {
        if (principal == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (!isNgo(principal) && !isAdmin(principal)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(claimRequestService.getClaimsByNgoId(ngoId));
    }

    @GetMapping("/donor/{donorId}")
    public ResponseEntity<List<ClaimRequest>> getClaimsByDonor(
            @PathVariable Long donorId,
            @AuthenticationPrincipal JwtUserPrincipal principal
    ) {
        if (principal == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (!isAdmin(principal) && !principal.getId().equals(donorId)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(claimRequestService.getClaimsByDonorId(donorId));
    }

    @PutMapping("/{id}/status")
    public ResponseEntity<ClaimRequest> updateClaimStatus(
            @PathVariable Long id,
            @RequestParam DonationStatus status,
            @AuthenticationPrincipal JwtUserPrincipal principal
    ) throws EntityNotFoundException {
        if (principal == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        ClaimRequest claim = claimRequestService.getClaimById(id);
        Donation donation = donationService.getDonationById(claim.getDonationId());
        if (!isAdmin(principal) && !principal.getId().equals(donation.getDonorId())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(claimRequestService.updateClaimStatus(id, status));
    }

    @PutMapping("/{id}/withdraw")
    public ResponseEntity<ClaimRequest> withdrawClaim(
            @PathVariable Long id,
            @RequestParam Long ngoId,
            @AuthenticationPrincipal JwtUserPrincipal principal
    ) throws EntityNotFoundException {
        if (principal == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (!isNgo(principal) && !isAdmin(principal)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(claimRequestService.withdrawClaim(id, ngoId));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ClaimRequest> getClaim(
            @PathVariable Long id,
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @AuthenticationPrincipal JwtUserPrincipal principal
    ) throws EntityNotFoundException {
        if (principal == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        ClaimRequest claim = claimRequestService.getClaimById(id);
        Donation donation = donationService.getDonationById(claim.getDonationId());
        if (isAdmin(principal) || principal.getId().equals(donation.getDonorId())) {
            return ResponseEntity.ok(claim);
        }
        if (isNgo(principal)) {
            Long ngoId = ngoIdentityClient.resolveNgoId(authorization);
            if (ngoId != null && claim.getNgoId() == ngoId) {
                return ResponseEntity.ok(claim);
            }
        }
        return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
    }

    /** Donor offers exactly 3 pickup dates (next 30 days). */
    @PostMapping("/{id}/pickup-dates")
    public ResponseEntity<ClaimRequest> offerPickupDates(
            @PathVariable Long id,
            @RequestBody OfferPickupDatesRequest request,
            @AuthenticationPrincipal JwtUserPrincipal principal
    ) throws EntityNotFoundException {
        if (principal == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        return ResponseEntity.ok(
                claimRequestService.offerPickupDates(
                        id, principal.getId(), request != null ? request.getDates() : null));
    }

    /** NGO selects one of the donor's three offered dates. */
    @PostMapping("/{id}/schedule-pickup")
    public ResponseEntity<ClaimRequest> schedulePickup(
            @PathVariable Long id,
            @RequestBody SchedulePickupRequest request,
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @AuthenticationPrincipal JwtUserPrincipal principal
    ) throws EntityNotFoundException {
        if (principal == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (!isNgo(principal) && !isAdmin(principal)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        Long ngoId = isAdmin(principal)
                ? claimRequestService.getClaimById(id).getNgoId()
                : ngoIdentityClient.resolveNgoId(authorization);
        return ResponseEntity.ok(
                claimRequestService.schedulePickup(
                        id,
                        ngoId,
                        request != null ? request.getScheduledDate() : null));
    }

    /** NGO generates a short-lived pickup OTP emailed to the donor. */
    @PostMapping("/{id}/pickup-otp")
    public ResponseEntity<ClaimRequest> generatePickupOtp(
            @PathVariable Long id,
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @AuthenticationPrincipal JwtUserPrincipal principal
    ) throws EntityNotFoundException {
        if (principal == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (!isNgo(principal) && !isAdmin(principal)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        Long ngoId = isAdmin(principal)
                ? claimRequestService.getClaimById(id).getNgoId()
                : ngoIdentityClient.resolveNgoId(authorization);
        return ResponseEntity.ok(claimRequestService.generatePickupOtp(id, ngoId));
    }

    /** NGO enters the donor's OTP to mark the item collected. */
    @PostMapping("/{id}/verify-pickup-otp")
    public ResponseEntity<ClaimRequest> verifyPickupOtp(
            @PathVariable Long id,
            @RequestBody VerifyPickupOtpRequest request,
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @AuthenticationPrincipal JwtUserPrincipal principal
    ) throws EntityNotFoundException {
        if (principal == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (!isNgo(principal) && !isAdmin(principal)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        Long ngoId = isAdmin(principal)
                ? claimRequestService.getClaimById(id).getNgoId()
                : ngoIdentityClient.resolveNgoId(authorization);
        return ResponseEntity.ok(
                claimRequestService.verifyPickupOtp(
                        id, ngoId, request != null ? request.getOtp() : null));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<String> deleteClaim(
            @PathVariable Long id,
            @AuthenticationPrincipal JwtUserPrincipal principal
    ) {
        if (principal == null || !isAdmin(principal)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        claimRequestService.deleteClaim(id);
        return ResponseEntity.ok("Claim deleted successfully");
    }
}
