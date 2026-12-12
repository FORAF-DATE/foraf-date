package org.foraf.medp.domain;

import java.time.Instant;
import java.util.UUID;

/** Raised when a schedule block is created for a specialist. */
public record AvailabilityBlockedEvent(UUID specialistId, UUID blockId, Instant startAt, Instant endAt,
                                       String reason) {
}
