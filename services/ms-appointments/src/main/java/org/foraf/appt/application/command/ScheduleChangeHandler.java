package org.foraf.appt.application.command;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.foraf.appt.application.port.AppointmentRepository;
import org.foraf.appt.application.port.NotFoundException;
import org.foraf.appt.application.port.ServiceCatalog;
import org.foraf.appt.domain.ActorType;
import org.foraf.appt.domain.Appointment;
import org.foraf.appt.domain.AppointmentStatus;
import org.foraf.appt.domain.ClinicCancellation;
import org.foraf.appt.domain.TimeSlot;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reacts to what the clinic can no longer attend. A confirmed appointment is flagged so it can be moved, and its hold is
 * released; when nothing could take it, because the service or everybody who performs it is gone, it is cancelled.
 */
@Service
public class ScheduleChangeHandler {

    private static final Instant NO_END = Instant.parse("9999-01-01T00:00:00Z");

    private final AppointmentRepository appointments;
    private final ServiceCatalog catalog;
    private final Clock clock;

    public ScheduleChangeHandler(AppointmentRepository appointments, ServiceCatalog catalog, Clock clock) {
        this.appointments = appointments;
        this.catalog = catalog;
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
            Map<UUID, Appointment> found = new LinkedHashMap<>();
            appointments.findUpcoming(specialistId, clock.instant(), NO_END).forEach(one -> found.put(one.id(), one));
            // Those already waiting for a new time may have lost the last one who could take them.
            appointments.findAwaitingNewTime().forEach(one -> found.putIfAbsent(one.id(), one));
            Map<UUID, Boolean> attended = new HashMap<>();
            for (Appointment one : found.values()) {
                if (!attended.computeIfAbsent(one.serviceId(), service -> anyoneElseAttends(service, specialistId))) {
                    cancel(one, ClinicCancellation.NO_SPECIALIST);
                } else if (one.specialistId().equals(specialistId) && one.status() != AppointmentStatus.NOT_ATTENDED) {
                    // One that was not attended is already waiting for a new time.
                    affect(List.of(one), "The specialist was deactivated");
                }
            }
        }
    }

    private boolean anyoneElseAttends(UUID serviceId, UUID deactivated) {
        try {
            return catalog.specialistsFor(serviceId).stream().anyMatch(other -> !other.id().equals(deactivated));
        } catch (NotFoundException inactiveService) {
            return false;
        }
    }

    private void cancel(Appointment found, ClinicCancellation why) {
        appointments.update(found, found.cancel(ActorType.ADMINISTRATOR, why.name(), appointments.rules(),
                clock.instant()), ClinicCancellation.ACTOR, why.name());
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

    /** The appointments left outside new hours are flagged by the change of each specialist's schedule. */
    @Transactional
    public void clinicHoursChanged(UUID eventId, LocalTime closes) {
        if (appointments.registerEvent(eventId)) {
            appointments.saveClosingTime(closes);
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
            appointments.findUpcomingForService(serviceId, clock.instant())
                    .forEach(found -> cancel(found, ClinicCancellation.SERVICE_DEACTIVATED));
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
