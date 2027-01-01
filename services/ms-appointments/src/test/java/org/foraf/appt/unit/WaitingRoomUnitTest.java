package org.foraf.appt.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import org.foraf.appt.domain.WaitingRoom;
import org.junit.jupiter.api.Test;

class WaitingRoomUnitTest {

    private static final ZoneId CLINIC = ZoneId.of("America/Guayaquil");
    private static final Instant MIDNIGHT = Instant.parse("2027-01-04T05:00:00Z");

    private static Instant closedBefore(String now) {
        return WaitingRoom.closedBefore(Clock.fixed(Instant.parse(now), CLINIC), LocalTime.of(15, 0));
    }

    @Test
    void duringTheDayOnlyEarlierDaysAreClosed() {
        assertEquals(MIDNIGHT, closedBefore("2027-01-04T19:59:59Z"));
    }

    @Test
    void aLaterClosingKeepsTodayOpen() {
        assertEquals(MIDNIGHT, WaitingRoom.closedBefore(
                Clock.fixed(Instant.parse("2027-01-04T20:00:00Z"), CLINIC), LocalTime.of(18, 0)));
    }

    @Test
    void fromThreeInTheAfternoonTodayIsClosedToo() {
        assertEquals(Instant.parse("2027-01-04T20:00:00Z"), closedBefore("2027-01-04T20:00:00Z"));
    }
}
