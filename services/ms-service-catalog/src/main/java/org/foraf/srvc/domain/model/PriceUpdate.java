package org.foraf.srvc.domain.model;

import java.time.Instant;

/**
 * Tells the connected staff screens that the standard price changed. It deliberately carries no price: clients
 * re-read it through the REST endpoint, which checks what they may see.
 */
public record PriceUpdate(Instant occurredAt) {
}
