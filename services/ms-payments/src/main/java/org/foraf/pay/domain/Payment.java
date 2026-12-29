package org.foraf.pay.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * The payment of an appointment. It is immutable: every change returns the next version of it.
 *
 * @param providerPaymentId identifier at the gateway; only online payments have one
 * @param refund            how it is being given back
 */
public record Payment(UUID id, UUID appointmentId, UUID patientId, long amountCents, String currency,
                      PaymentMethod method, PaymentStatus status, String providerPaymentId, UUID registeredBy,
                      long version, Instant createdAt, Instant updatedAt, Refund refund) {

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
                PaymentStatus.PROCESSING, null, registeredBy, 1, now, now, Refund.NONE);
    }

    /** Money received at the desk: paid from the start. */
    public static Payment atCounter(UUID appointmentId, UUID patientId, long amountCents, String currency,
                                    UUID registeredBy, Instant now) {
        return new Payment(UUID.randomUUID(), appointmentId, patientId, amountCents, currency, PaymentMethod.COUNTER,
                PaymentStatus.PAID, null, registeredBy, 1, now, now, Refund.NONE);
    }

    public Payment to(PaymentStatus next, Instant now) {
        if (!status.canBecome(next)) {
            throw new InvalidPaymentException("A payment cannot go from " + status + " to " + next);
        }
        return next(next, providerPaymentId, withoutDeadline(), now);
    }

    /** The whole amount that was paid goes back. */
    public Payment requestRefund(RefundCause cause, Instant now) {
        if (status != PaymentStatus.PAID) {
            throw new InvalidPaymentException("Only a paid payment can be refunded");
        }
        return next(PaymentStatus.REFUND_PENDING, providerPaymentId, because(cause), now);
    }

    /** Money the gateway took for an attempt that had already been given up: it was never owed. */
    public Payment chargedAfterRelease(Instant now) {
        if (method != PaymentMethod.ONLINE
                || status != PaymentStatus.PENDING && status != PaymentStatus.CANCELLED) {
            throw new InvalidPaymentException("The payment was not given up");
        }
        return next(PaymentStatus.REFUND_PENDING, providerPaymentId, because(RefundCause.SYSTEM_FAILURE), now);
    }

    /** The patient did not attend: the money stays paid until the deadline to ask for it back. */
    public Payment awaitRefundRequest(Instant deadline, Instant now) {
        if (status != PaymentStatus.PAID || refund.deadline() != null) {
            throw new InvalidPaymentException("No refund deadline can be set on this payment");
        }
        return next(status, providerPaymentId,
                new Refund(null, Objects.requireNonNull(deadline), null, null, null), now);
    }

    public Payment forfeit(Instant now) {
        if (refund.deadline() == null || now.isBefore(refund.deadline())) {
            throw new InvalidPaymentException("A refund can still be asked for");
        }
        return to(PaymentStatus.FORFEITED, now);
    }

    /** After a no-show the money only goes back if the administrator accepts the reason, and in time. */
    public Payment authorizeRefund(UUID administrator, String reason, Instant now) {
        if (refund.authorizedBy() != null) {
            throw new RefundRefusedException(RefundRefusedException.Code.ALREADY_AUTHORIZED);
        }
        // A forfeited payment is one whose time ran out.
        if (status == PaymentStatus.FORFEITED
                || refund.deadline() != null && !now.isBefore(refund.deadline())) {
            throw new RefundRefusedException(RefundRefusedException.Code.WINDOW_CLOSED);
        }
        if (status != PaymentStatus.PAID || refund.deadline() == null) {
            throw new RefundRefusedException(RefundRefusedException.Code.NOT_ELIGIBLE);
        }
        return next(PaymentStatus.REFUND_PENDING, providerPaymentId, new Refund(RefundCause.NO_SHOW, null,
                Objects.requireNonNull(reason), Objects.requireNonNull(administrator), null), now);
    }

    /** The cash is handed out, once. */
    public Payment deliverRefund(UUID staff, Instant now) {
        if (method == PaymentMethod.COUNTER && status == PaymentStatus.REFUNDED) {
            throw new RefundRefusedException(RefundRefusedException.Code.ALREADY_DELIVERED);
        }
        if (method == PaymentMethod.COUNTER && status == PaymentStatus.PAID && refund.deadline() != null) {
            throw new RefundRefusedException(RefundRefusedException.Code.NOT_AUTHORIZED);
        }
        if (method != PaymentMethod.COUNTER || status != PaymentStatus.REFUND_PENDING) {
            throw new RefundRefusedException(RefundRefusedException.Code.NOT_ELIGIBLE);
        }
        return next(PaymentStatus.REFUNDED, providerPaymentId, new Refund(refund.cause(), null, refund.reason(),
                refund.authorizedBy(), Objects.requireNonNull(staff)), now);
    }

    private Refund because(RefundCause cause) {
        return new Refund(Objects.requireNonNull(cause), null, null, null, null);
    }

    private Refund withoutDeadline() {
        return new Refund(refund.cause(), null, refund.reason(), refund.authorizedBy(), refund.deliveredBy());
    }

    private Payment next(PaymentStatus next, String reference, Refund change, Instant now) {
        return new Payment(id, appointmentId, patientId, amountCents, currency, method, next, reference,
                registeredBy, version + 1, createdAt, now, change);
    }

    public Payment withProviderPaymentId(String reference, Instant now) {
        if (method != PaymentMethod.ONLINE || providerPaymentId != null) {
            throw new InvalidPaymentException("The gateway reference cannot be set on this payment");
        }
        return next(status, reference, refund, now);
    }
}
