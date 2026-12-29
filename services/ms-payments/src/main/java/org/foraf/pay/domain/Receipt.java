package org.foraf.pay.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * The proof of one movement: a payment receipt or a refund voucher. Once issued it does not change.
 *
 * @param document the JSON the PDF is drawn from
 */
public record Receipt(String id, UUID paymentId, Movement.Type type, String number, String verificationCode,
                      Instant issuedAt, String document) {

    /** A payment has at most one of each type, as it has one movement of each. */
    public static String idOf(UUID paymentId, Movement.Type type) {
        return paymentId + "-" + type;
    }
}
