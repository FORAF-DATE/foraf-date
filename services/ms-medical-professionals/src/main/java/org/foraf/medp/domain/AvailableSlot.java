package org.foraf.medp.domain;

import java.time.Instant;

/** A bookable time slot of a specialist, over {@code [startAt, endAt)}. */
public record AvailableSlot(Instant startAt, Instant endAt) {
}
