package org.foraf.pay.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * The payment of an appointment. It is immutable: every change returns the next version of it.
 *
 * @param providerPaymentId identifier at the gateway; only online payments have one
 * @param refundCause       why it is being or was given back
 * @param refundDeadline    after a no-show, until when a refund can be authorized
 */
public record Payment(UUID id, UUID appointmentId, UUID patientId, long amountCents, String currency,
                      PaymentMethod method, PaymentStatus status, String providerPaymentId, UUID registeredBy,
                      long version, Instant createdAt, Instant updatedAt, RefundCause refundCause, Instant refundDeadline) {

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
                PaymentStatus.PROCESSING, null, registeredBy, 1, now, now, null, null);
    }

    /** Money received at the desk: paid from the start. */
    public static Payment atCounter(UUID appointmentId, UUID patientId, long amountCents, String currency,
                                    UUID registeredBy, Instant now) {
        return new Payment(UUID.randomUUID(), appointmentId, patientId, amountCents, currency, PaymentMethod.COUNTER,
                PaymentStatus.PAID, null, registeredBy, 1, now, now, null, null);
    }

    public Payment to(PaymentStatus next, Instant now) {
        if (!status.canBecome(next)) {
            throw new InvalidPaymentException("A payment cannot go from " + status + " to " + next);
        }
        return next(next, providerPaymentId, refundCause, null, now);
    }

    /** The whole amount that was paid goes back. */
    public Payment requestRefund(RefundCause cause, Instant now) {
        if (status != PaymentStatus.PAID) {
            throw new InvalidPaymentException("Only a paid payment can be refunded");
        }
        return next(PaymentStatus.REFUND_PENDING, providerPaymentId, Objects.requireNonNull(cause), null, now);
    }

    /** Money the gateway took for an attempt that had already been given up: it was never owed. */
    public Payment chargedAfterRelease(Instant now) {
        if (method != PaymentMethod.ONLINE
                || status != PaymentStatus.PENDING && status != PaymentStatus.CANCELLED) {
            throw new InvalidPaymentException("The payment was not given up");
        }
        return next(PaymentStatus.REFUND_PENDING, providerPaymentId, RefundCause.SYSTEM_FAILURE, null, now);
    }

    /** The patient did not attend: the money stays paid until the deadline to ask for it back. */
    public Payment awaitRefundRequest(Instant deadline, Instant now) {
        if (status != PaymentStatus.PAID || refundDeadline != null) {
            throw new InvalidPaymentException("No refund deadline can be set on this payment");
        }
        return next(status, providerPaymentId, null, Objects.requireNonNull(deadline), now);
    }

    public Payment forfeit(Instant now) {
        if (refundDeadline == null || now.isBefore(refundDeadline)) {
            throw new InvalidPaymentException("A refund can still be asked for");
        }
        return to(PaymentStatus.FORFEITED, now);
    }

    private Payment next(PaymentStatus next, String reference, RefundCause cause, Instant deadline, Instant now) {
        return new Payment(id, appointmentId, patientId, amountCents, currency, method, next, reference,
                registeredBy, version + 1, createdAt, now, cause, deadline);
    }

    public Payment withProviderPaymentId(String reference, Instant now) {
        if (method != PaymentMethod.ONLINE || providerPaymentId != null) {
            throw new InvalidPaymentException("The gateway reference cannot be set on this payment");
        }
        return next(status, reference, refundCause, refundDeadline, now);
    }
}
