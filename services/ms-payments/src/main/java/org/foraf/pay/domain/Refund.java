package org.foraf.pay.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * How a payment is being given back.
 *
 * @param cause        why it is being or was given back
 * @param deadline     after a no-show, until when a refund can be authorized
 * @param reason       why the administrator authorized it
 * @param authorizedBy the administrator, only after a no-show
 * @param deliveredBy  who handed the cash out
 */
public record Refund(RefundCause cause, Instant deadline, String reason, UUID authorizedBy, UUID deliveredBy) {

    public static final Refund NONE = new Refund(null, null, null, null, null);
}
