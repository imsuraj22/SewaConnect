package com.service;

import com.dto.PayoutAccountRequest;
import com.dto.PayoutAccountResponse;
import com.entity.NGO;
import com.entity.NgoPayoutAccount;
import com.entity.PayoutAccountStatus;
import com.exceptions.EntityNotFoundException;
import com.repository.NGORepository;
import com.repository.NgoPayoutAccountRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
public class NgoPayoutAccountService {

    private final NgoPayoutAccountRepository payoutAccountRepository;
    private final NGORepository ngoRepository;
    private final AesGcmEncryptionService encryptionService;

    public NgoPayoutAccountService(
            NgoPayoutAccountRepository payoutAccountRepository,
            NGORepository ngoRepository,
            AesGcmEncryptionService encryptionService
    ) {
        this.payoutAccountRepository = payoutAccountRepository;
        this.ngoRepository = ngoRepository;
        this.encryptionService = encryptionService;
    }

    @Transactional(readOnly = true)
    public PayoutAccountResponse getForUser(Long userId) {
        NGO ngo = requireApprovedNgo(userId);
        return payoutAccountRepository.findByNgoId(ngo.getId())
                .map(this::toMaskedResponse)
                .orElse(null);
    }

    @Transactional
    public PayoutAccountResponse upsertForUser(Long userId, PayoutAccountRequest request) {
        NGO ngo = requireApprovedNgo(userId);
        if (request == null) {
            throw new IllegalArgumentException("Payout account details are required");
        }
        if (!StringUtils.hasText(request.getAccountHolderName())) {
            throw new IllegalArgumentException("Account holder name is required");
        }
        if (!StringUtils.hasText(request.getBankName())) {
            throw new IllegalArgumentException("Bank name is required");
        }

        NgoPayoutAccount account = payoutAccountRepository.findByNgoId(ngo.getId())
                .orElseGet(NgoPayoutAccount::new);
        boolean isNew = account.getId() == null;

        String accountNumberRaw = request.getAccountNumber();
        String routingRaw = request.getRoutingCode();
        boolean hasAccountNumber = StringUtils.hasText(accountNumberRaw);
        boolean hasRouting = StringUtils.hasText(routingRaw);

        if (isNew && (!hasAccountNumber || !hasRouting)) {
            throw new IllegalArgumentException("Account number and IFSC/routing code are required");
        }

        String accountNumber = null;
        String routingCode = null;
        if (hasAccountNumber) {
            accountNumber = normalizeAccountNumber(accountNumberRaw);
            validateAccountNumber(accountNumber);
        }
        if (hasRouting) {
            routingCode = normalizeRoutingCode(routingRaw);
            validateRoutingCode(routingCode);
        }

        String country = normalizeCountry(request.getCountry());
        String currency = normalizeCurrency(request.getCurrency());
        validateCountryCurrency(country, currency);

        account.setNgoId(ngo.getId());
        account.setAccountHolderName(request.getAccountHolderName().trim());
        account.setBankName(request.getBankName().trim());
        account.setCountry(country);
        account.setCurrency(currency);

        if (hasAccountNumber) {
            account.setAccountNumberEncrypted(encryptionService.encrypt(accountNumber));
            account.setAccountLast4(accountNumber.substring(accountNumber.length() - 4));
        }
        if (hasRouting) {
            account.setRoutingCodeEncrypted(encryptionService.encrypt(routingCode));
        }

        if (isNew && (!StringUtils.hasText(account.getAccountNumberEncrypted())
                || !StringUtils.hasText(account.getRoutingCodeEncrypted()))) {
            throw new IllegalArgumentException("Account number and IFSC/routing code are required");
        }

        // Re-submit for verification whenever details change
        account.setStatus(PayoutAccountStatus.SUBMITTED);

        NgoPayoutAccount saved = payoutAccountRepository.save(account);
        return toMaskedResponse(saved);
    }

    @Transactional
    public PayoutAccountResponse verifyByAdmin(Long ngoId) {
        NgoPayoutAccount account = payoutAccountRepository.findByNgoId(ngoId)
                .orElseThrow(() -> new EntityNotFoundException(
                        "No payout account found for NGO " + ngoId));
        account.setStatus(PayoutAccountStatus.VERIFIED);
        return toMaskedResponse(payoutAccountRepository.save(account));
    }

    /** Server-side use only (future payouts). Never expose via public API. */
    @Transactional(readOnly = true)
    public String decryptAccountNumber(Long ngoId) {
        NgoPayoutAccount account = payoutAccountRepository.findByNgoId(ngoId)
                .orElseThrow(() -> new EntityNotFoundException(
                        "No payout account found for NGO " + ngoId));
        return encryptionService.decrypt(account.getAccountNumberEncrypted());
    }

    private NGO requireApprovedNgo(Long userId) {
        NGO ngo = ngoRepository.findByUserId(userId)
                .orElseThrow(() -> new EntityNotFoundException("NGO not found for user " + userId));
        NgoAccessControl.assertApproved(ngo);
        return ngo;
    }

    /** Strip spaces/hyphens; keep alphanumeric for IBAN-style accounts. */
    static String normalizeAccountNumber(String value) {
        return value.replaceAll("[\\s-]+", "").trim().toUpperCase();
    }

    static String normalizeRoutingCode(String value) {
        return value.replaceAll("[\\s-]+", "").trim().toUpperCase();
    }

    private static void validateAccountNumber(String accountNumber) {
        if (!accountNumber.matches("^[A-Z0-9]{6,34}$")) {
            throw new IllegalArgumentException(
                    "Account number must be 6–34 letters/digits (spaces and hyphens are removed)");
        }
    }

    private static void validateRoutingCode(String routing) {
        if (!routing.matches("^[A-Z0-9]{4,20}$")) {
            throw new IllegalArgumentException(
                    "IFSC / routing code must be 4–20 letters/digits");
        }
    }

    private static void validateCountryCurrency(String country, String currency) {
        if (country.length() != 2 || !country.matches("^[A-Z]{2}$")) {
            throw new IllegalArgumentException("Country must be a 2-letter code (e.g. IN, US)");
        }
        if (currency.length() != 3 || !currency.matches("^[A-Z]{3}$")) {
            throw new IllegalArgumentException("Currency must be a 3-letter code (e.g. INR, USD)");
        }
    }

    private static String normalizeCountry(String country) {
        if (!StringUtils.hasText(country)) {
            return "IN";
        }
        return country.trim().toUpperCase();
    }

    private static String normalizeCurrency(String currency) {
        if (!StringUtils.hasText(currency)) {
            return "INR";
        }
        return currency.trim().toUpperCase();
    }

    private PayoutAccountResponse toMaskedResponse(NgoPayoutAccount account) {
        PayoutAccountResponse res = new PayoutAccountResponse();
        res.setId(account.getId());
        res.setNgoId(account.getNgoId());
        res.setAccountHolderName(account.getAccountHolderName());
        res.setBankName(account.getBankName());
        res.setAccountLast4(account.getAccountLast4());
        res.setMaskedAccountNumber("••••" + account.getAccountLast4());
        res.setCountry(account.getCountry());
        res.setCurrency(account.getCurrency());
        res.setStatus(account.getStatus() != null ? account.getStatus().name() : null);
        res.setUpdatedAt(account.getUpdatedAt());
        return res;
    }
}
