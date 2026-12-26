package org.foraf.appt.domain;

import java.time.Instant;
import java.util.Objects;

public record TimeSlot(Instant start, Instant end) {

    public TimeSlot {
        Objects.requireNonNull(start);
        Objects.requireNonNull(end);
        if (!start.isBefore(end)) {
            throw new IllegalArgumentException("A time slot must start before it ends");
        }
    }
}
