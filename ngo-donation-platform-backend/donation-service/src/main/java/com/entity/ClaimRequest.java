package com.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
public class ClaimRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private long id;

    @NotNull
    private long donationId;

    @NotNull
    private long ngoId;

    @Enumerated(EnumType.STRING)
    @NotNull
    private DonationStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private PickupStatus pickupStatus = PickupStatus.NONE;

    private LocalDate offeredDate1;
    private LocalDate offeredDate2;
    private LocalDate offeredDate3;
    private LocalDate scheduledPickupDate;

    private LocalDateTime donorDatesDeadline;
    private LocalDateTime ngoSelectDeadline;

    /** End of grace after scheduled pickup day; missed OTP → no-show release. */
    private LocalDateTime collectionDeadline;

    @JsonIgnore
    @Column(length = 12)
    private String pickupOtpCode;

    private LocalDateTime pickupOtpExpiresAt;

    @JsonIgnore
    private LocalDateTime pickupOtpIssuedAt;

    private LocalDate createdAt;
    private LocalDate updatedAt;

    public ClaimRequest() {
    }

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

    public DonationStatus getStatus() {
        return status;
    }

    public void setStatus(DonationStatus status) {
        this.status = status;
    }

    public PickupStatus getPickupStatus() {
        return pickupStatus;
    }

    public void setPickupStatus(PickupStatus pickupStatus) {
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

    public String getPickupOtpCode() {
        return pickupOtpCode;
    }

    public void setPickupOtpCode(String pickupOtpCode) {
        this.pickupOtpCode = pickupOtpCode;
    }

    public LocalDateTime getPickupOtpExpiresAt() {
        return pickupOtpExpiresAt;
    }

    public void setPickupOtpExpiresAt(LocalDateTime pickupOtpExpiresAt) {
        this.pickupOtpExpiresAt = pickupOtpExpiresAt;
    }

    public LocalDateTime getPickupOtpIssuedAt() {
        return pickupOtpIssuedAt;
    }

    public void setPickupOtpIssuedAt(LocalDateTime pickupOtpIssuedAt) {
        this.pickupOtpIssuedAt = pickupOtpIssuedAt;
    }

    /** True when an unused OTP is currently outstanding (code never exposed). */
    public boolean isPickupOtpActive() {
        return pickupOtpCode != null
                && !pickupOtpCode.isBlank()
                && pickupOtpExpiresAt != null
                && pickupOtpExpiresAt.isAfter(LocalDateTime.now());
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

    @PrePersist
    public void onCreate() {
        this.createdAt = LocalDate.now();
        this.updatedAt = LocalDate.now();
        if (this.pickupStatus == null) {
            this.pickupStatus = PickupStatus.NONE;
        }
    }

    @PreUpdate
    public void onUpdate() {
        this.updatedAt = LocalDate.now();
    }
}
