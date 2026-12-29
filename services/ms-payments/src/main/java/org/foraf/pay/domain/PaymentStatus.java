package org.foraf.pay.domain;

import java.util.Set;

public enum PaymentStatus {
    PENDING, PROCESSING, PAID, REFUND_PENDING, REFUNDED, FORFEITED;

    boolean canBecome(PaymentStatus next) {
        return switch (this) {
            case PENDING -> Set.of(PROCESSING, PAID).contains(next);
            // Back to PENDING when the card is rejected or the attempt is abandoned.
            case PROCESSING -> Set.of(PAID, PENDING).contains(next);
            case PAID -> Set.of(REFUND_PENDING, FORFEITED).contains(next);
            case REFUND_PENDING -> next == REFUNDED;
            case REFUNDED, FORFEITED -> false;
        };
    }

    /** A payment holds its appointment, so that no other payment can be started for it, unless it is pending. */
    public boolean holdsAppointment() {
        return this != PENDING;
    }
}
