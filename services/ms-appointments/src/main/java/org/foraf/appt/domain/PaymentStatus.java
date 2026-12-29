package org.foraf.appt.domain;

/** Where the payment of an appointment stands, as MS-Payments tells it. */
public enum PaymentStatus {
    PENDING, PROCESSING, PAID, REFUND_PENDING, REFUNDED, FORFEITED, CANCELLED
}
