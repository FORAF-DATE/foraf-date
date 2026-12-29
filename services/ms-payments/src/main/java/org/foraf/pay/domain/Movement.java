package org.foraf.pay.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Money that came in or went out. Movements are only added, never changed or deleted. A payment has at most one of
 * each type, which its identifier enforces. The amount is always the one of the payment.
 */
public record Movement(String id, UUID paymentId, UUID appointmentId, UUID patientId, Type type,
                       PaymentMethod method, long amountCents, String currency, UUID userId, Instant createdAt) {

    public enum Type {
        CHARGE, REFUND
    }

    public static Movement charge(Payment payment, UUID userId, Instant now) {
        require(payment, PaymentStatus.PAID);
        return of(payment, Type.CHARGE, userId, now);
    }

    /** The charge of money that arrived too late, recorded together with its refund request. */
    public static Movement lateCharge(Payment payment, UUID userId, Instant now) {
        require(payment, PaymentStatus.REFUND_PENDING);
        return of(payment, Type.CHARGE, userId, now);
    }

    public static Movement refund(Payment payment, UUID userId, Instant now) {
        require(payment, PaymentStatus.REFUNDED);
        return of(payment, Type.REFUND, userId, now);
    }

    private static void require(Payment payment, PaymentStatus status) {
        if (payment.status() != status) {
            throw new InvalidPaymentException("The payment is not " + status);
        }
    }

    private static Movement of(Payment payment, Type type, UUID userId, Instant now) {
        return new Movement(payment.id() + "#" + type, payment.id(), payment.appointmentId(), payment.patientId(),
                type, payment.method(), payment.amountCents(), payment.currency(), Objects.requireNonNull(userId), now);
    }
}
