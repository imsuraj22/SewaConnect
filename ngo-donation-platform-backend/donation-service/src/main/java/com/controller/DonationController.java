package com.controller;

import com.entity.Donation;
import com.entity.DonationStatus;
import com.exceptions.EntityNotFoundException;
import com.ngo.security.JwtUserPrincipal;
import com.service.DonationService;
import com.service.NgoIdentityClient;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

@RestController
@RequestMapping("/donations")
public class DonationController {

    private final DonationService donationService;
    private final NgoIdentityClient ngoIdentityClient;

    public DonationController(DonationService donationService, NgoIdentityClient ngoIdentityClient) {
        this.donationService = donationService;
        this.ngoIdentityClient = ngoIdentityClient;
    }

    private static boolean isAdmin(JwtUserPrincipal principal) {
        return principal != null && principal.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }

    private static boolean isNgo(JwtUserPrincipal principal) {
        return principal != null && principal.getAuthorities().stream()
                .anyMatch(a -> "ROLE_NGO".equals(a.getAuthority()));
    }

    @PostMapping()
    public ResponseEntity<Donation> createDonation(
            @RequestPart("donation") Donation donation,
            @RequestPart(value = "images", required = false) MultipartFile[] images,
            @AuthenticationPrincipal JwtUserPrincipal principal
    ) throws IOException {
        if (principal == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        donation.setDonorId(principal.getId());
        Donation savedDonation = donationService.createDonation(donation, images);
        return ResponseEntity.ok(savedDonation);
    }

    @GetMapping("/{id}")
    public ResponseEntity<Donation> getDonationById(
            @PathVariable Long id,
            @AuthenticationPrincipal JwtUserPrincipal principal
    ) throws EntityNotFoundException {
        if (principal == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        Donation donation = donationService.getDonationById(id);
        if (!isAdmin(principal)
                && !principal.getId().equals(donation.getDonorId())
                && !isNgo(principal)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(donation);
    }

    @GetMapping("/donor/{donorId}")
    public ResponseEntity<List<Donation>> getDonationsByDonor(
            @PathVariable Long donorId,
            @AuthenticationPrincipal JwtUserPrincipal principal
    ) {
        if (principal == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (!isAdmin(principal) && !principal.getId().equals(donorId)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(donationService.getDonationsByDonor(donorId));
    }

    @GetMapping("/ngo/{ngoId}")
    public ResponseEntity<List<Donation>> getDonationsByNgo(
            @PathVariable Long ngoId,
            @AuthenticationPrincipal JwtUserPrincipal principal,
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        if (principal == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (isAdmin(principal)) {
            return ResponseEntity.ok(donationService.getDonationsByNgo(ngoId));
        }
        if (!isNgo(principal)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        Long resolved = ngoIdentityClient.resolveNgoId(authorization);
        if (!resolved.equals(ngoId)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(donationService.getDonationsByNgo(ngoId));
    }

    /**
     * Update donation lifecycle status.
     * Donor: status=WITHDRAWN
     * NGO: status=ACCEPTED|NOT_AVAILABLE — NGO id resolved from JWT via ngo-service
     */
    @PatchMapping("/{id}/status")
    public ResponseEntity<Donation> updateDonationStatus(
            @PathVariable Long id,
            @RequestParam DonationStatus status,
            @RequestParam(required = false) Long ngoId,
            @AuthenticationPrincipal JwtUserPrincipal principal,
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) throws EntityNotFoundException {
        if (principal == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        boolean admin = isAdmin(principal);
        Long actorDonorId = null;
        Long actorNgoId = null;

        if (status == DonationStatus.WITHDRAWN) {
            actorDonorId = principal.getId();
        } else if (status == DonationStatus.ACCEPTED || status == DonationStatus.NOT_AVAILABLE) {
            if (!admin && !isNgo(principal)) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
            }
            if (admin && ngoId != null) {
                actorNgoId = ngoId;
            } else {
                actorNgoId = ngoIdentityClient.resolveNgoId(authorization);
            }
        } else {
            return ResponseEntity.badRequest().build();
        }

        Donation updated = donationService.updateDonationStatus(
                id, status, actorDonorId, actorNgoId, admin);
        return ResponseEntity.ok(updated);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteDonation(
            @PathVariable Long id,
            @AuthenticationPrincipal JwtUserPrincipal principal
    ) throws EntityNotFoundException {
        if (principal == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        Donation donation = donationService.getDonationById(id);
        if (!isAdmin(principal) && !principal.getId().equals(donation.getDonorId())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        donationService.assertDonorMayDelete(donation);
        donationService.deleteDonation(id);
        return ResponseEntity.noContent().build();
    }
}
