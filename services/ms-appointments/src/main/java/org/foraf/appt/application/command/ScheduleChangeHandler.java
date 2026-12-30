package org.foraf.appt.application.command;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.foraf.appt.application.port.AppointmentRepository;
import org.foraf.appt.domain.ActorType;
import org.foraf.appt.domain.Appointment;
import org.foraf.appt.domain.AppointmentStatus;
import org.foraf.appt.domain.TimeSlot;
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

    /** The appointments on those days of the week (1 is Monday) stay flagged even if the day is activated again. */
    @Transactional
    public void daysDeactivated(UUID eventId, UUID specialistId, Set<Integer> days) {
        if (appointments.registerEvent(eventId)) {
            affect(appointments.findUpcoming(specialistId, clock.instant(), NO_END).stream()
                    .filter(found -> days.contains(found.slot().start().atZone(clock.getZone())
                            .getDayOfWeek().getValue()))
                    .toList(), "The specialist no longer attends that day");
        }
    }

    /** A time the specialist attends on a day of the week (1 is Monday). */
    public record Window(int dayOfWeek, LocalTime startTime, LocalTime endTime) {
    }

    @Transactional
    public void hoursChanged(UUID eventId, UUID specialistId, List<Window> windows) {
        if (appointments.registerEvent(eventId)) {
            affect(appointments.findUpcoming(specialistId, clock.instant(), NO_END).stream()
                    .filter(found -> windows.stream().noneMatch(window -> covers(window, found.slot())))
                    .toList(), "The specialist no longer attends at that time");
        }
    }

    @Transactional
    public void servicesChanged(UUID eventId, UUID specialistId, Set<UUID> serviceIds) {
        if (appointments.registerEvent(eventId)) {
            affect(appointments.findUpcoming(specialistId, clock.instant(), NO_END).stream()
                    .filter(found -> !serviceIds.contains(found.serviceId()))
                    .toList(), "The specialist no longer performs the service");
        }
    }

    @Transactional
    public void serviceDeactivated(UUID eventId, UUID serviceId) {
        if (appointments.registerEvent(eventId)) {
            affect(appointments.findUpcomingForService(serviceId, clock.instant()), "The service was deactivated");
        }
    }

    private boolean covers(Window window, TimeSlot slot) {
        var start = slot.start().atZone(clock.getZone());
        var end = slot.end().atZone(clock.getZone()).toLocalTime();
        return start.getDayOfWeek().getValue() == window.dayOfWeek()
                && !start.toLocalTime().isBefore(window.startTime()) && !end.isAfter(window.endTime());
    }

    private void affect(UUID specialistId, Instant from, Instant to, String reason) {
        affect(appointments.findUpcoming(specialistId, from, to), reason);
    }

    private void affect(List<Appointment> affected, String reason) {
        for (Appointment found : affected) {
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
