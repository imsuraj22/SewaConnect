package com.entity;

/**
 * Pickup scheduling for in-kind item claims only.
 * Money/bundle claims keep {@link #NONE}.
 */
public enum PickupStatus {
    NONE,
    AWAITING_DATES,
    DATES_OFFERED,
    SCHEDULED,
    /** Door OTP verified; claim/donation accepted. */
    COLLECTED,
    RELEASED
}
