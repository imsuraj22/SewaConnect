package com.dto;

/**
 * Minimal NGO payload for Kafka notifications (e.g. item-claim ban email).
 */
public class NGODto {

    private Long id;
    private Long userId;
    private String name;
    private String contactEmail;
    private int consecutiveItemNoShowCount;
    private boolean itemClaimBanned;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getContactEmail() {
        return contactEmail;
    }

    public void setContactEmail(String contactEmail) {
        this.contactEmail = contactEmail;
    }

    public int getConsecutiveItemNoShowCount() {
        return consecutiveItemNoShowCount;
    }

    public void setConsecutiveItemNoShowCount(int consecutiveItemNoShowCount) {
        this.consecutiveItemNoShowCount = consecutiveItemNoShowCount;
    }

    public boolean isItemClaimBanned() {
        return itemClaimBanned;
    }

    public void setItemClaimBanned(boolean itemClaimBanned) {
        this.itemClaimBanned = itemClaimBanned;
    }
}
