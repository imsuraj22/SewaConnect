package com.service;

import com.config.RazorpayConfig;
import com.dto.PaymentOrderResponse;
import com.dto.PaymentStatusResponse;
import com.dto.VerifyPaymentRequest;
import com.entity.Donation;
import com.entity.DonationStatus;
import com.entity.DonationType;
import com.entity.PaymentStatus;
import com.exceptions.AccessForbiddenException;
import com.exceptions.EntityNotFoundException;
import com.razorpay.Order;
import com.razorpay.Payment;
import com.razorpay.RazorpayClient;
import com.razorpay.RazorpayException;
import com.razorpay.Utils;
import com.repository.DonationRepository;
import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

@Service
public class PaymentService {

    private final DonationRepository donationRepository;
    private final RazorpayConfig razorpayConfig;

    @Value("${razorpay.webhook-secret:}")
    private String webhookSecret;

    public PaymentService(DonationRepository donationRepository, RazorpayConfig razorpayConfig) {
        this.donationRepository = donationRepository;
        this.razorpayConfig = razorpayConfig;
    }

    @Transactional
    public PaymentOrderResponse createOrder(Long donationId, Long donorId)
            throws EntityNotFoundException {
        requireRazorpayConfigured();
        RazorpayClient client = client();
        Donation donation = requireOwnedDonation(donationId, donorId);
        assertPayable(donation);

        if (donation.getPaymentStatus() == PaymentStatus.PAID) {
            throw new IllegalArgumentException("This donation is already paid");
        }

        // Reuse existing unpaid order when possible (skip when locally canceled)
        if (StringUtils.hasText(donation.getPaymentOrderId())
                && donation.getPaymentStatus() != PaymentStatus.CANCELED) {
            try {
                Order existing = client.orders.fetch(donation.getPaymentOrderId());
                String status = asString(existing.get("status"));
                if ("paid".equalsIgnoreCase(status)) {
                    markPaid(donation, asString(existing.get("id")));
                    return toOrderResponse(donation, existing);
                }
                if ("created".equalsIgnoreCase(status) || "attempted".equalsIgnoreCase(status)) {
                    donation.setPaymentStatus(
                            "attempted".equalsIgnoreCase(status)
                                    ? PaymentStatus.PROCESSING
                                    : PaymentStatus.INTENT_CREATED);
                    donationRepository.save(donation);
                    return toOrderResponse(donation, existing);
                }
            } catch (RazorpayException ignored) {
                // Fall through and create a fresh order
            }
        }

        long amountPaise = toPaise(donation.getAmount());
        String currency = normalizeCurrency(donation.getCurrency());
        assertSupportedCurrency(currency);

        try {
            JSONObject request = new JSONObject();
            request.put("amount", amountPaise);
            request.put("currency", currency);
            // Must be unique across orders — append millis to avoid receipt collisions on retry
            request.put("receipt", "donation_" + donation.getId() + "_" + System.currentTimeMillis());
            JSONObject notes = new JSONObject();
            notes.put("donationId", String.valueOf(donation.getId()));
            notes.put("donorId", String.valueOf(donation.getDonorId()));
            request.put("notes", notes);

            Order order = client.orders.create(request);
            donation.setPaymentOrderId(asString(order.get("id")));
            donation.setPaymentStatus(PaymentStatus.INTENT_CREATED);
            donation.setLastPaymentError(null);
            donationRepository.save(donation);
            return toOrderResponse(donation, order);
        } catch (RazorpayException ex) {
            donation.setPaymentStatus(PaymentStatus.FAILED);
            donation.setLastPaymentError(trimError(ex.getMessage()));
            donationRepository.save(donation);
            throw new IllegalArgumentException("Could not create payment order: " + ex.getMessage());
        }
    }

    @Transactional
    public PaymentStatusResponse verifyPayment(VerifyPaymentRequest request, Long donorId)
            throws EntityNotFoundException {
        requireRazorpayConfigured();
        if (request == null || request.getDonationId() == null) {
            throw new IllegalArgumentException("donationId is required");
        }
        if (!StringUtils.hasText(request.getRazorpayOrderId())
                || !StringUtils.hasText(request.getRazorpayPaymentId())
                || !StringUtils.hasText(request.getRazorpaySignature())) {
            throw new IllegalArgumentException("Razorpay order id, payment id, and signature are required");
        }

        Donation donation = requireOwnedDonation(request.getDonationId(), donorId);
        if (donation.getPaymentStatus() == PaymentStatus.PAID) {
            return toStatusResponse(donation);
        }
        // Must already have an order from create-order — never accept an arbitrary paid order
        if (!StringUtils.hasText(donation.getPaymentOrderId())) {
            throw new IllegalArgumentException(
                    "No payment order found for this donation. Create an order first.");
        }
        String orderId = request.getRazorpayOrderId().trim();
        if (!donation.getPaymentOrderId().equals(orderId)) {
            throw new IllegalArgumentException("Order id does not match this donation");
        }

        try {
            JSONObject attributes = new JSONObject();
            attributes.put("razorpay_order_id", orderId);
            attributes.put("razorpay_payment_id", request.getRazorpayPaymentId().trim());
            attributes.put("razorpay_signature", request.getRazorpaySignature().trim());
            boolean ok = Utils.verifyPaymentSignature(attributes, razorpayConfig.getKeySecret());
            if (!ok) {
                throw new IllegalArgumentException("Invalid payment signature");
            }
        } catch (RazorpayException ex) {
            throw new IllegalArgumentException("Invalid payment signature");
        }

        // Confirm amount/currency against Razorpay order (prevents underpay attachment)
        try {
            Order order = client().orders.fetch(orderId);
            assertOrderMatchesDonation(donation, order);
        } catch (RazorpayException ex) {
            throw new IllegalArgumentException("Could not validate payment order: " + ex.getMessage());
        }

        markPaid(donation, orderId);
        return toStatusResponse(donation);
    }

    @Transactional
    public PaymentStatusResponse syncFromRazorpay(Long donationId, Long donorId)
            throws EntityNotFoundException {
        requireRazorpayConfigured();
        RazorpayClient client = client();
        Donation donation = requireOwnedDonation(donationId, donorId);
        if (!StringUtils.hasText(donation.getPaymentOrderId())) {
            return toStatusResponse(donation);
        }
        try {
            Order order = client.orders.fetch(donation.getPaymentOrderId());
            String status = asString(order.get("status"));
            if ("paid".equalsIgnoreCase(status)) {
                assertOrderMatchesDonation(donation, order);
                markPaid(donation, asString(order.get("id")));
                return toStatusResponse(donation);
            }

            List<Payment> payments = client.orders.fetchPayments(donation.getPaymentOrderId());
            boolean sawCaptured = false;
            boolean sawFailed = false;
            String failMessage = null;
            for (Payment payment : payments) {
                String payStatus = asString(payment.get("status"));
                if ("captured".equalsIgnoreCase(payStatus) || "authorized".equalsIgnoreCase(payStatus)) {
                    sawCaptured = true;
                    break;
                }
                if ("failed".equalsIgnoreCase(payStatus)) {
                    sawFailed = true;
                    Object err = payment.get("error_description");
                    failMessage = err != null ? String.valueOf(err) : "Payment failed";
                }
            }

            if (sawCaptured) {
                assertOrderMatchesDonation(donation, order);
                markPaid(donation, donation.getPaymentOrderId());
            } else if ("attempted".equalsIgnoreCase(status)) {
                donation.setPaymentStatus(PaymentStatus.PROCESSING);
                donationRepository.save(donation);
            } else if (sawFailed) {
                donation.setPaymentStatus(PaymentStatus.FAILED);
                donation.setLastPaymentError(trimError(failMessage));
                donationRepository.save(donation);
            } else if ("created".equalsIgnoreCase(status)) {
                donation.setPaymentStatus(PaymentStatus.INTENT_CREATED);
                donationRepository.save(donation);
            }
            return toStatusResponse(donation);
        } catch (RazorpayException ex) {
            throw new IllegalArgumentException("Could not sync payment: " + ex.getMessage());
        }
    }

    @Transactional
    public void handleWebhook(String payload, String signature) {
        if (!StringUtils.hasText(webhookSecret) || webhookSecret.contains("replace")) {
            throw new IllegalArgumentException(
                    "razorpay.webhook-secret is not configured.");
        }
        if (!StringUtils.hasText(signature)) {
            throw new IllegalArgumentException("Missing X-Razorpay-Signature header");
        }
        if (!StringUtils.hasText(payload)) {
            throw new IllegalArgumentException("Empty webhook payload");
        }
        try {
            boolean ok = Utils.verifyWebhookSignature(payload, signature, webhookSecret.trim());
            if (!ok) {
                throw new RazorpayException("Invalid Razorpay webhook signature");
            }
        } catch (RazorpayException e) {
            throw new IllegalArgumentException("Invalid Razorpay webhook signature");
        }

        JSONObject body = new JSONObject(payload);
        String event = body.optString("event", "");
        if (!"payment.captured".equals(event) && !"order.paid".equals(event)) {
            return;
        }

        JSONObject payloadObj = body.optJSONObject("payload");
        if (payloadObj == null) {
            return;
        }

        String orderId = null;
        JSONObject paymentEntity = null;
        if (payloadObj.has("payment")) {
            paymentEntity = payloadObj.getJSONObject("payment").optJSONObject("entity");
            if (paymentEntity != null) {
                orderId = paymentEntity.optString("order_id", null);
            }
        }
        if (!StringUtils.hasText(orderId) && payloadObj.has("order")) {
            JSONObject orderEntity = payloadObj.getJSONObject("order").optJSONObject("entity");
            if (orderEntity != null) {
                orderId = orderEntity.optString("id", null);
            }
        }
        if (!StringUtils.hasText(orderId)) {
            return;
        }

        Donation donation = donationRepository.findByPaymentOrderId(orderId).orElse(null);
        if (donation == null && paymentEntity != null) {
            JSONObject notes = paymentEntity.optJSONObject("notes");
            if (notes != null && notes.has("donationId")) {
                try {
                    Object raw = notes.get("donationId");
                    donation = donationRepository.findById(Long.valueOf(String.valueOf(raw)))
                            .orElse(null);
                } catch (Exception ignored) {
                    /* fall through */
                }
            }
        }
        if (donation == null) {
            return;
        }
        markPaid(donation, orderId);
    }

    @Transactional
    public void cancelOpenPaymentIfNeeded(Donation donation) {
        if (donation.getPaymentStatus() == PaymentStatus.PAID) {
            throw new IllegalArgumentException(
                    "This donation is already paid and cannot be withdrawn. Request a refund instead.");
        }
        if (donation.getPaymentStatus() == PaymentStatus.NOT_REQUIRED) {
            return;
        }
        // Razorpay orders are not cancelled via API the same way; mark local status only
        donation.setPaymentStatus(PaymentStatus.CANCELED);
        donation.setLastPaymentError(null);
        donationRepository.save(donation);
    }

    @Transactional(readOnly = true)
    public PaymentStatusResponse getStatus(Long donationId, Long donorId)
            throws EntityNotFoundException {
        Donation donation = requireOwnedDonation(donationId, donorId);
        return toStatusResponse(donation);
    }

    public boolean requiresPayment(Donation donation) {
        return donation.getDonationType() == DonationType.DIRECT_MONETARY
                || donation.getDonationType() == DonationType.PACKAGE;
    }

    private RazorpayClient client() {
        try {
            return razorpayConfig.createClient();
        } catch (RazorpayException ex) {
            throw new IllegalStateException(
                    "Razorpay is not configured. Set razorpay.key-id (rzp_test_...) and razorpay.key-secret in donation-service.");
        }
    }

    private void assertPayable(Donation donation) {
        if (!requiresPayment(donation)) {
            throw new IllegalArgumentException("This donation type does not require payment");
        }
        if (donation.getDonationStatus() != DonationStatus.PENDING) {
            throw new IllegalArgumentException(
                    "Only pending donations can be paid (current: " + donation.getDonationStatus() + ")");
        }
        if (donation.getAmount() == null || donation.getAmount() <= 0) {
            throw new IllegalArgumentException("Donation amount must be greater than zero");
        }
        // Razorpay INR minimum is typically 100 paise (₹1)
        if (donation.getAmount() < 1.0) {
            throw new IllegalArgumentException("Razorpay requires a minimum amount of ₹1");
        }
        if (!StringUtils.hasText(donation.getCurrency())) {
            throw new IllegalArgumentException("Donation currency is required");
        }
        assertSupportedCurrency(normalizeCurrency(donation.getCurrency()));
    }

    private void assertSupportedCurrency(String currency) {
        // Indian Razorpay test accounts are INR-first; reject obvious mismatches early
        if (!"INR".equals(currency)) {
            throw new IllegalArgumentException(
                    "Razorpay integration currently supports INR only. Set currency to INR.");
        }
    }

    private void assertOrderMatchesDonation(Donation donation, Order order) {
        Object amountObj = order.get("amount");
        if (!(amountObj instanceof Number number)) {
            throw new IllegalArgumentException("Razorpay order amount is missing");
        }
        long expectedPaise = toPaise(donation.getAmount());
        if (number.longValue() != expectedPaise) {
            throw new IllegalArgumentException(
                    "Paid amount does not match donation (expected "
                            + expectedPaise + " paise)");
        }
        String orderCurrency = asString(order.get("currency"));
        String expectedCurrency = normalizeCurrency(donation.getCurrency());
        if (orderCurrency != null && !expectedCurrency.equalsIgnoreCase(orderCurrency)) {
            throw new IllegalArgumentException("Paid currency does not match donation");
        }
    }

    private Donation requireOwnedDonation(Long donationId, Long donorId)
            throws EntityNotFoundException {
        Donation donation = donationRepository.findById(donationId)
                .orElseThrow(() -> new EntityNotFoundException(
                        "Donation with id " + donationId + " not found"));
        if (donorId == null || !donorId.equals(donation.getDonorId())) {
            throw new AccessForbiddenException("You can only pay for your own donations");
        }
        return donation;
    }

    private void markPaid(Donation donation, String orderId) {
        boolean alreadyPaid = donation.getPaymentStatus() == PaymentStatus.PAID
                && donation.getPaidAt() != null;
        if (alreadyPaid) {
            return;
        }
        donation.setPaymentStatus(PaymentStatus.PAID);
        if (StringUtils.hasText(orderId)) {
            donation.setPaymentOrderId(orderId);
        }
        if (donation.getPaidAt() == null) {
            donation.setPaidAt(LocalDateTime.now());
        }
        donation.setLastPaymentError(null);
        donationRepository.save(donation);
    }

    private PaymentOrderResponse toOrderResponse(Donation donation, Order order) {
        PaymentOrderResponse res = new PaymentOrderResponse();
        res.setDonationId(donation.getId());
        res.setOrderId(asString(order.get("id")));
        Object amount = order.get("amount");
        if (amount instanceof Number number) {
            res.setAmountPaise(number.longValue());
        } else {
            res.setAmountPaise(toPaise(donation.getAmount()));
        }
        Object currency = order.get("currency");
        res.setCurrency(currency != null ? String.valueOf(currency) : normalizeCurrency(donation.getCurrency()));
        res.setKeyId(razorpayConfig.getKeyId());
        res.setPaymentStatus(donation.getPaymentStatus() != null
                ? donation.getPaymentStatus().name()
                : null);
        return res;
    }

    private PaymentStatusResponse toStatusResponse(Donation donation) {
        PaymentStatusResponse res = new PaymentStatusResponse();
        res.setDonationId(donation.getId());
        res.setPaymentStatus(donation.getPaymentStatus() != null
                ? donation.getPaymentStatus().name()
                : null);
        res.setDonationStatus(donation.getDonationStatus() != null
                ? donation.getDonationStatus().name()
                : null);
        res.setPaymentOrderId(donation.getPaymentOrderId());
        res.setPaidAt(donation.getPaidAt());
        res.setLastPaymentError(donation.getLastPaymentError());
        res.setAmount(donation.getAmount());
        res.setCurrency(donation.getCurrency());
        return res;
    }

    private void requireRazorpayConfigured() {
        if (!razorpayConfig.isConfigured()) {
            throw new IllegalStateException(
                    "Razorpay is not configured. Set razorpay.key-id (rzp_test_...) and razorpay.key-secret in donation-service.");
        }
    }

    static long toPaise(Double amount) {
        if (amount == null || amount <= 0) {
            throw new IllegalArgumentException("Invalid amount");
        }
        return Math.round(amount * 100.0);
    }

    static String normalizeCurrency(String currency) {
        if (!StringUtils.hasText(currency)) {
            return "INR";
        }
        return currency.trim().toUpperCase(Locale.ROOT);
    }

    private static String asString(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static String trimError(String msg) {
        if (msg == null) return null;
        return msg.length() > 900 ? msg.substring(0, 900) : msg;
    }
}
