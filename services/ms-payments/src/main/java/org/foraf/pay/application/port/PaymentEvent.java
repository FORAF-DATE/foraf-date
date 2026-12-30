package org.foraf.pay.application.port;

import java.time.Instant;
import java.util.UUID;
import org.foraf.pay.domain.Payment;

/** What other services learn about a payment on {@code payments.events}: identifiers and status only. */
public record PaymentEvent(UUID eventId, String type, UUID paymentId, UUID appointmentId, UUID patientId,
                           String status, Instant occurredAt) {

    public static PaymentEvent of(Payment payment) {
        String type = switch (payment.status()) {
            case PROCESSING -> "PaymentProcessing";
            // A paid payment changes again only when a no-show opens the time to ask for the money back.
            case PAID -> payment.refund().deadline() == null ? "PaymentApproved" : "RefundWindowOpened";
            case PENDING -> "PaymentFailed";
            case CANCELLED -> "PaymentCancelled";
            case REFUND_PENDING -> "RefundRequested";
            case REFUNDED -> "PaymentRefunded";
            case FORFEITED -> "PaymentForfeited";
        };
        return new PaymentEvent(UUID.randomUUID(), type, payment.id(), payment.appointmentId(), payment.patientId(),
                payment.status().name(), payment.updatedAt());
    }
}
