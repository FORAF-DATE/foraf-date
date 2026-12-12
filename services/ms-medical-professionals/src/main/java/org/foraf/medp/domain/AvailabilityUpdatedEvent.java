package org.foraf.medp.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * Raised when the weekly schedule is replaced or a block is released. A {@code null} range means that every
 * future date of the specialist is affected.
 */
public record AvailabilityUpdatedEvent(UUID specialistId, Instant affectedFrom, Instant affectedTo) {

    public static AvailabilityUpdatedEvent allDates(UUID specialistId) {
        return new AvailabilityUpdatedEvent(specialistId, null, null);
    }

    public static AvailabilityUpdatedEvent range(UUID specialistId, Instant from, Instant to) {
        return new AvailabilityUpdatedEvent(specialistId, from, to);
    }
}
