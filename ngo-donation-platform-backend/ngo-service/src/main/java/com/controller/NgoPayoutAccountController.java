package com.controller;

import com.dto.PayoutAccountRequest;
import com.dto.PayoutAccountResponse;
import com.ngo.security.JwtUserPrincipal;
import com.service.NgoPayoutAccountService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/ngos")
public class NgoPayoutAccountController {

    private final NgoPayoutAccountService payoutAccountService;

    public NgoPayoutAccountController(NgoPayoutAccountService payoutAccountService) {
        this.payoutAccountService = payoutAccountService;
    }

    @GetMapping("/workspace/me/payout-account")
    public ResponseEntity<PayoutAccountResponse> getMyPayoutAccount(
            @AuthenticationPrincipal JwtUserPrincipal principal
    ) {
        if (principal == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        PayoutAccountResponse response = payoutAccountService.getForUser(principal.getId());
        if (response == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(response);
    }

    @PutMapping("/workspace/me/payout-account")
    public ResponseEntity<PayoutAccountResponse> saveMyPayoutAccount(
            @RequestBody PayoutAccountRequest request,
            @AuthenticationPrincipal JwtUserPrincipal principal
    ) {
        if (principal == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        return ResponseEntity.ok(payoutAccountService.upsertForUser(principal.getId(), request));
    }

    /** Admin marks payout account verified (ready for future payouts). */
    @PostMapping("/{ngoId}/payout-account/verify")
    public ResponseEntity<PayoutAccountResponse> verifyPayoutAccount(
            @PathVariable Long ngoId,
            @AuthenticationPrincipal JwtUserPrincipal principal
    ) {
        if (principal == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        boolean admin = principal.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        if (!admin) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(payoutAccountService.verifyByAdmin(ngoId));
    }
}
