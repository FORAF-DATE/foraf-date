package org.foraf.pay.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * The payment of an appointment. It is immutable: every change returns the next version of it.
 *
 * @param providerPaymentId identifier at the gateway; only online payments have one
 */
public record Payment(UUID id, UUID appointmentId, UUID patientId, long amountCents, String currency,
                      PaymentMethod method, PaymentStatus status, String providerPaymentId, UUID registeredBy,
                      long version, Instant createdAt, Instant updatedAt) {

    public Payment {
        Objects.requireNonNull(id);
        Objects.requireNonNull(appointmentId);
        Objects.requireNonNull(patientId);
        Objects.requireNonNull(currency);
        Objects.requireNonNull(method);
        Objects.requireNonNull(status);
        Objects.requireNonNull(registeredBy);
        // A price of 0.00 has not been set yet: nothing can be charged.
        if (amountCents <= 0) {
            throw new InvalidPaymentException("There is no price to charge");
        }
    }

    /** An online attempt: it waits for the gateway to tell the result. */
    public static Payment online(UUID appointmentId, UUID patientId, long amountCents, String currency,
                                 UUID registeredBy, Instant now) {
        return new Payment(UUID.randomUUID(), appointmentId, patientId, amountCents, currency, PaymentMethod.ONLINE,
                PaymentStatus.PROCESSING, null, registeredBy, 1, now, now);
    }

    /** Money received at the desk: paid from the start. */
    public static Payment atCounter(UUID appointmentId, UUID patientId, long amountCents, String currency,
                                    UUID registeredBy, Instant now) {
        return new Payment(UUID.randomUUID(), appointmentId, patientId, amountCents, currency, PaymentMethod.COUNTER,
                PaymentStatus.PAID, null, registeredBy, 1, now, now);
    }

    public Payment to(PaymentStatus next, Instant now) {
        if (!status.canBecome(next)) {
            throw new InvalidPaymentException("A payment cannot go from " + status + " to " + next);
        }
        return new Payment(id, appointmentId, patientId, amountCents, currency, method, next, providerPaymentId,
                registeredBy, version + 1, createdAt, now);
    }

    public Payment withProviderPaymentId(String reference, Instant now) {
        if (method != PaymentMethod.ONLINE || providerPaymentId != null) {
            throw new InvalidPaymentException("The gateway reference cannot be set on this payment");
        }
        return new Payment(id, appointmentId, patientId, amountCents, currency, method, status, reference,
                registeredBy, version + 1, createdAt, now);
    }
}
