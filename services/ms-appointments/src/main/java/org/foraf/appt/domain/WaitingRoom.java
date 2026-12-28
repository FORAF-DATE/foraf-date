package org.foraf.appt.domain;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

/** When the clinic stops expecting to attend whoever is still waiting. */
public final class WaitingRoom {

    /** The clinic closes. */
    private static final LocalTime CLOSES = LocalTime.of(15, 0);

    private WaitingRoom() {
    }

    /** Patients whose appointment started before this moment are no longer waiting. */
    public static Instant closedBefore(Clock clock) {
        Instant now = clock.instant();
        LocalDate today = LocalDate.ofInstant(now, clock.getZone());
        boolean closed = !now.isBefore(today.atTime(CLOSES).atZone(clock.getZone()).toInstant());
        return closed ? now : today.atStartOfDay(clock.getZone()).toInstant();
    }
}
