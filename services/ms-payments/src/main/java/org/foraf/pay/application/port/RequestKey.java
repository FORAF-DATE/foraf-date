package org.foraf.pay.application.port;

import java.util.UUID;

/**
 * Identifies a request that may arrive more than once.
 *
 * @param key         the Idempotency-Key sent by the client; it is private to the user
 * @param requestHash fingerprint of what was asked, so a key cannot be reused for something else
 */
public record RequestKey(UUID userId, String key, String requestHash) {
}
