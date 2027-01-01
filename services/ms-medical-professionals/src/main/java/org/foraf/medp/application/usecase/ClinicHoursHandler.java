package org.foraf.medp.application.usecase;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.foraf.medp.application.port.AgendaUpdateNotifier;
import org.foraf.medp.application.port.AvailabilityCache;
import org.foraf.medp.application.port.ClinicHoursRepository;
import org.foraf.medp.application.port.ScheduleEventPublisher;
import org.foraf.medp.application.port.SpecialistRepository;
import org.foraf.medp.application.port.WeeklyScheduleRepository;
import org.foraf.medp.domain.AgendaUpdate;
import org.foraf.medp.domain.AgendaUpdateType;
import org.foraf.medp.domain.ClinicHours;
import org.foraf.medp.domain.Specialist;
import org.foraf.medp.domain.SpecialistStatus;
import org.foraf.medp.domain.WeeklySchedule;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/** The clinic's opening and closing time. A change moves every weekly schedule to the new hours. */
@Service
public class ClinicHoursHandler {

    private final ClinicHoursRepository clinicHours;
    private final WeeklyScheduleRepository schedules;
    private final SpecialistRepository specialists;
    private final ScheduleEventPublisher eventPublisher;
    private final AvailabilityCache availabilityCache;
    private final AgendaUpdateNotifier agendaNotifier;
    private final TransactionOperations transaction;

    public ClinicHoursHandler(ClinicHoursRepository clinicHours, WeeklyScheduleRepository schedules,
                              SpecialistRepository specialists,
                              ScheduleEventPublisher eventPublisher, AvailabilityCache availabilityCache,
                              AgendaUpdateNotifier agendaNotifier, TransactionOperations transaction) {
        this.clinicHours = clinicHours;
        this.schedules = schedules;
        this.specialists = specialists;
        this.eventPublisher = eventPublisher;
        this.availabilityCache = availabilityCache;
        this.agendaNotifier = agendaNotifier;
        this.transaction = transaction;
    }

    public ClinicHours current() {
        return clinicHours.current();
    }

    public ClinicHours change(ClinicHours hours) {
        ClinicHours previous = clinicHours.current();
        if (hours.equals(previous)) {
            return previous;
        }
        List<WeeklySchedule> moved = schedules.findAll().stream()
                .map(schedule -> schedule.movedTo(previous, hours))
                .toList();
        // Nobody books with a deactivated specialist: its schedule moves without telling anyone.
        Set<UUID> active = specialists.search(null, SpecialistStatus.ACTIVE).stream()
                .map(Specialist::id)
                .collect(Collectors.toSet());
        List<WeeklySchedule> announced = moved.stream()
                .filter(schedule -> active.contains(schedule.specialistId()))
                .toList();
        transaction.executeWithoutResult(status -> {
            clinicHours.save(hours);
            eventPublisher.publishClinicHoursChanged(hours);
            moved.forEach(schedules::replace);
            announced.forEach(eventPublisher::publishHoursChanged);
        });
        announced.forEach(schedule -> {
            availabilityCache.evictSpecialist(schedule.specialistId());
            agendaNotifier.notifyUpdate(new AgendaUpdate(AgendaUpdateType.SCHEDULE_REPLACED,
                    schedule.specialistId(), Instant.now()));
        });
        return hours;
    }
}
