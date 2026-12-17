package com.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Kafka / API payload for claim requests (not a JPA entity).
 */
public class ClaimRequestDTO {

    private long id;
    private long donationId;
    private long ngoId;
    private Long donorId;
    private String itemName;
    private String status;
    private String pickupStatus;
    private LocalDate offeredDate1;
    private LocalDate offeredDate2;
    private LocalDate offeredDate3;
    private LocalDate scheduledPickupDate;
    private LocalDateTime donorDatesDeadline;
    private LocalDateTime ngoSelectDeadline;
    private LocalDateTime collectionDeadline;
    private LocalDateTime pickupOtpExpiresAt;
    /** Set only on Kafka pickup-otp events — never returned from REST. */
    private String otpCode;
    private LocalDate createdAt;
    private LocalDate updatedAt;

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public long getDonationId() {
        return donationId;
    }

    public void setDonationId(long donationId) {
        this.donationId = donationId;
    }

    public long getNgoId() {
        return ngoId;
    }

    public void setNgoId(long ngoId) {
        this.ngoId = ngoId;
    }

    public Long getDonorId() {
        return donorId;
    }

    public void setDonorId(Long donorId) {
        this.donorId = donorId;
    }

    public String getItemName() {
        return itemName;
    }

    public void setItemName(String itemName) {
        this.itemName = itemName;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getPickupStatus() {
        return pickupStatus;
    }

    public void setPickupStatus(String pickupStatus) {
        this.pickupStatus = pickupStatus;
    }

    public LocalDate getOfferedDate1() {
        return offeredDate1;
    }

    public void setOfferedDate1(LocalDate offeredDate1) {
        this.offeredDate1 = offeredDate1;
    }

    public LocalDate getOfferedDate2() {
        return offeredDate2;
    }

    public void setOfferedDate2(LocalDate offeredDate2) {
        this.offeredDate2 = offeredDate2;
    }

    public LocalDate getOfferedDate3() {
        return offeredDate3;
    }

    public void setOfferedDate3(LocalDate offeredDate3) {
        this.offeredDate3 = offeredDate3;
    }

    public LocalDate getScheduledPickupDate() {
        return scheduledPickupDate;
    }

    public void setScheduledPickupDate(LocalDate scheduledPickupDate) {
        this.scheduledPickupDate = scheduledPickupDate;
    }

    public LocalDateTime getDonorDatesDeadline() {
        return donorDatesDeadline;
    }

    public void setDonorDatesDeadline(LocalDateTime donorDatesDeadline) {
        this.donorDatesDeadline = donorDatesDeadline;
    }

    public LocalDateTime getNgoSelectDeadline() {
        return ngoSelectDeadline;
    }

    public void setNgoSelectDeadline(LocalDateTime ngoSelectDeadline) {
        this.ngoSelectDeadline = ngoSelectDeadline;
    }

    public LocalDateTime getCollectionDeadline() {
        return collectionDeadline;
    }

    public void setCollectionDeadline(LocalDateTime collectionDeadline) {
        this.collectionDeadline = collectionDeadline;
    }

    public LocalDateTime getPickupOtpExpiresAt() {
        return pickupOtpExpiresAt;
    }

    public void setPickupOtpExpiresAt(LocalDateTime pickupOtpExpiresAt) {
        this.pickupOtpExpiresAt = pickupOtpExpiresAt;
    }

    public String getOtpCode() {
        return otpCode;
    }

    public void setOtpCode(String otpCode) {
        this.otpCode = otpCode;
    }

    public LocalDate getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDate createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDate getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDate updatedAt) {
        this.updatedAt = updatedAt;
    }
}
