package org.foraf.appt.unit;

import static org.foraf.appt.domain.AppointmentStatus.CANCELLED;
import static org.foraf.appt.domain.AppointmentStatus.CHECKED_IN;
import static org.foraf.appt.domain.AppointmentStatus.COMPLETED;
import static org.foraf.appt.domain.AppointmentStatus.CONFIRMED;
import static org.foraf.appt.domain.AppointmentStatus.EXPIRED;
import static org.foraf.appt.domain.AppointmentStatus.HELD;
import static org.foraf.appt.domain.AppointmentStatus.IN_CONSULTATION;
import static org.foraf.appt.domain.AppointmentStatus.NOT_ATTENDED;
import static org.foraf.appt.domain.AppointmentStatus.NO_SHOW;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;
import java.util.Set;
import org.foraf.appt.domain.AppointmentStatus;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class AppointmentStatusUnitTest {

    private static final Map<AppointmentStatus, Set<AppointmentStatus>> ALLOWED = Map.of(
            HELD, Set.of(CONFIRMED, EXPIRED, CANCELLED),
            CONFIRMED, Set.of(CHECKED_IN, CANCELLED, NO_SHOW),
            NO_SHOW, Set.of(),
            CHECKED_IN, Set.of(IN_CONSULTATION, NOT_ATTENDED, NO_SHOW),
            IN_CONSULTATION, Set.of(COMPLETED),
            COMPLETED, Set.of(),
            CANCELLED, Set.of(),
            EXPIRED, Set.of(),
            NOT_ATTENDED, Set.of(CONFIRMED, CANCELLED));

    @ParameterizedTest
    @EnumSource(AppointmentStatus.class)
    void onlyTheLifecycleTransitionsAreAllowed(AppointmentStatus from) {
        for (AppointmentStatus next : AppointmentStatus.values()) {
            assertEquals(ALLOWED.get(from).contains(next), from.canBecome(next), from + " -> " + next);
        }
    }
}
