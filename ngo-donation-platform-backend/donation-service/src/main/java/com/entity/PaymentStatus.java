package com.entity;

public enum PaymentStatus {
    /** In-kind donation — no gateway payment. */
    NOT_REQUIRED,
    /** Monetary/package donation created, no order yet. */
    UNPAID,
    /** Razorpay order created; waiting for checkout. */
    INTENT_CREATED,
    /** Extra authentication / retry required. */
    REQUIRES_ACTION,
    /** Payment attempt in progress. */
    PROCESSING,
    /** Payment succeeded and verified. */
    PAID,
    /** Hard failure. */
    FAILED,
    /** Order abandoned (e.g. donor withdrew). */
    CANCELED
}
