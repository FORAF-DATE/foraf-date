package org.foraf.appt.application.command;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.foraf.appt.application.port.AppointmentRepository;
import org.foraf.appt.domain.ActorType;
import org.foraf.appt.domain.Appointment;
import org.foraf.appt.domain.AppointmentStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reacts to a specialist who can no longer attend. Confirmed appointments are flagged, never cancelled; holds are
 * released so they cannot be confirmed.
 */
@Service
public class ScheduleChangeHandler {

    private static final Instant NO_END = Instant.parse("9999-01-01T00:00:00Z");

    private final AppointmentRepository appointments;
    private final Clock clock;

    public ScheduleChangeHandler(AppointmentRepository appointments, Clock clock) {
        this.appointments = appointments;
        this.clock = clock;
    }

    @Transactional
    public void scheduleBlocked(UUID eventId, UUID specialistId, Instant from, Instant to) {
        if (appointments.registerEvent(eventId)) {
            Instant now = clock.instant();
            affect(specialistId, from.isAfter(now) ? from : now, to, "The specialist's schedule was blocked");
        }
    }

    @Transactional
    public void specialistDeactivated(UUID eventId, UUID specialistId) {
        if (appointments.registerEvent(eventId)) {
            affect(specialistId, clock.instant(), NO_END, "The specialist was deactivated");
        }
    }

    private void affect(UUID specialistId, Instant from, Instant to, String reason) {
        for (Appointment found : appointments.findUpcoming(specialistId, from, to)) {
            if (found.status() == AppointmentStatus.HELD) {
                appointments.update(found,
                        found.cancel(ActorType.ADMINISTRATOR, reason, appointments.rules(), clock.instant()), null,
                        reason);
            } else if (!found.needsReschedule()) {
                appointments.update(found, found.requireReschedule(), null, reason);
            }
        }
    }
}
