package org.foraf.pay.application.port;

import java.util.Optional;
import java.util.UUID;
import org.foraf.pay.domain.Payment;

/** Takes online payments. Card data goes from the client to the gateway and never reaches this service. */
public interface PaymentGateway {

    /**
     * @param reference    identifier of the attempt at the gateway
     * @param clientSecret lets the client send the card straight to the gateway
     */
    record Attempt(String reference, String clientSecret) {
    }

    enum State {
        /** Waiting for the card or for the bank. */
        OPEN,
        SUCCEEDED,
        /** The card was rejected; the attempt is still alive until it is cancelled. */
        FAILED,
        CANCELLED,
        /** The money was given back. */
        REFUNDED
    }

    record Notice(UUID paymentId, String reference, State state) {
    }

    /** Asking again for the same payment returns the same attempt. */
    Attempt open(Payment payment);

    State state(String reference);

    /** Returns {@code CANCELLED}, or {@code SUCCEEDED} when the money had already been taken. */
    State cancel(String reference);

    /**
     * Gives back the whole payment. Asking again for the same payment does not refund it twice.
     *
     * @return false while the gateway is still processing it
     */
    boolean refund(Payment payment);

    /**
     * Reads a notification of the gateway.
     *
     * @return empty when it is about something this service does not follow
     * @throws InvalidSignatureException when it was not signed by the gateway
     */
    Optional<Notice> read(String payload, String signature);
}
