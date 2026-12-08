package com.example.hardwarestore.payment;

/**
 * PENDING until the provider's webhook says how it went. SUCCEEDED and FAILED are final.
 */
public enum PaymentStatus {
    PENDING,
    SUCCEEDED,
    FAILED
}
