package com.controller;

import com.dto.CreatePaymentOrderRequest;
import com.dto.PaymentOrderResponse;
import com.dto.PaymentStatusResponse;
import com.dto.VerifyPaymentRequest;
import com.exceptions.EntityNotFoundException;
import com.ngo.security.JwtUserPrincipal;
import com.service.PaymentService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.StreamUtils;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/payments")
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping("/create-order")
    public ResponseEntity<PaymentOrderResponse> createOrder(
            @RequestBody CreatePaymentOrderRequest request,
            @AuthenticationPrincipal JwtUserPrincipal principal
    ) throws EntityNotFoundException {
        if (principal == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (request == null || request.getDonationId() == null) {
            throw new IllegalArgumentException("donationId is required");
        }
        return ResponseEntity.ok(
                paymentService.createOrder(request.getDonationId(), principal.getId()));
    }

    @PostMapping("/verify")
    public ResponseEntity<PaymentStatusResponse> verify(
            @RequestBody VerifyPaymentRequest request,
            @AuthenticationPrincipal JwtUserPrincipal principal
    ) throws EntityNotFoundException {
        if (principal == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        return ResponseEntity.ok(paymentService.verifyPayment(request, principal.getId()));
    }

    @PostMapping("/sync/{donationId}")
    public ResponseEntity<PaymentStatusResponse> sync(
            @PathVariable Long donationId,
            @AuthenticationPrincipal JwtUserPrincipal principal
    ) throws EntityNotFoundException {
        if (principal == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        return ResponseEntity.ok(paymentService.syncFromRazorpay(donationId, principal.getId()));
    }

    @GetMapping("/{donationId}")
    public ResponseEntity<PaymentStatusResponse> status(
            @PathVariable Long donationId,
            @AuthenticationPrincipal JwtUserPrincipal principal
    ) throws EntityNotFoundException {
        if (principal == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        return ResponseEntity.ok(paymentService.getStatus(donationId, principal.getId()));
    }

    /** Razorpay → server. No JWT; verified via X-Razorpay-Signature over raw body. */
    @PostMapping("/webhook")
    public ResponseEntity<String> webhook(
            HttpServletRequest request,
            @RequestHeader(value = "X-Razorpay-Signature", required = false) String signature
    ) throws IOException {
        String payload = StreamUtils.copyToString(request.getInputStream(), StandardCharsets.UTF_8);
        paymentService.handleWebhook(payload, signature);
        return ResponseEntity.ok("ok");
    }
}
