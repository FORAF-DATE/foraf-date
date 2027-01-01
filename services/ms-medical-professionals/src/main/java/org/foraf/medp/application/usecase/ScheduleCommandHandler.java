package org.foraf.medp.application.usecase;

import java.time.Instant;
import java.time.ZoneId;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.UUID;
import org.foraf.medp.application.port.AgendaUpdateNotifier;
import org.foraf.medp.application.port.AvailabilityCache;
import org.foraf.medp.application.port.ClinicHoursRepository;
import org.foraf.medp.application.port.ScheduleBlockRepository;
import org.foraf.medp.application.port.ScheduleEventPublisher;
import org.foraf.medp.application.port.SpecialistRepository;
import org.foraf.medp.application.port.WeeklyScheduleRepository;
import org.foraf.medp.domain.AgendaUpdate;
import org.foraf.medp.domain.AgendaUpdateType;
import org.foraf.medp.domain.Caller;
import org.foraf.medp.domain.ScheduleBlock;
import org.foraf.medp.domain.ScheduleBlockNotFoundException;
import org.foraf.medp.domain.Specialist;
import org.foraf.medp.domain.SpecialistNotFoundException;
import org.foraf.medp.domain.WeeklySchedule;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Command side for agendas. Every operation first checks that the specialist exists and that the caller may
 * manage that agenda, then validates the payload. The change and its availability event are stored in one
 * transaction; once committed, the specialist availability cache is evicted and the connected clients are told.
 */
@Service
public class ScheduleCommandHandler {

    private final SpecialistRepository specialists;
    private final WeeklyScheduleRepository schedules;
    private final ScheduleBlockRepository blocks;
    private final AvailabilityCache availabilityCache;
    private final AgendaUpdateNotifier agendaNotifier;
    private final TransactionOperations transaction;
    private final ScheduleEventPublisher eventPublisher;
    private final ZoneId clinicZone;
    private final ClinicHoursRepository clinicHours;

    public ScheduleCommandHandler(SpecialistRepository specialists, WeeklyScheduleRepository schedules,
                                  ScheduleBlockRepository blocks, AvailabilityCache availabilityCache,
                                  AgendaUpdateNotifier agendaNotifier, TransactionOperations transaction,
                                  ScheduleEventPublisher eventPublisher, ZoneId clinicZone,
                                  ClinicHoursRepository clinicHours) {
        this.specialists = specialists;
        this.schedules = schedules;
        this.blocks = blocks;
        this.availabilityCache = availabilityCache;
        this.agendaNotifier = agendaNotifier;
        this.transaction = transaction;
        this.eventPublisher = eventPublisher;
        this.clinicZone = clinicZone;
        this.clinicHours = clinicHours;
    }

    /** Replaces the whole weekly schedule; an empty list clears it. */
    public WeeklySchedule replaceWeeklySchedule(ReplaceWeeklyScheduleCommand command) {
        authorize(command.caller(), command.specialistId());
        WeeklySchedule schedule = WeeklySchedule.of(command.specialistId(), command.slots())
                .requireWorkingHours(clinicHours.current());
        transaction.executeWithoutResult(status -> {
            Set<Integer> deactivated = days(schedules.findBySpecialist(schedule.specialistId()));
            deactivated.removeAll(days(schedule));
            schedules.replace(schedule);
            if (!deactivated.isEmpty()) {
                eventPublisher.publishDaysDeactivated(schedule.specialistId(), deactivated);
            }
            // A day that stays may now end earlier or start later.
            eventPublisher.publishHoursChanged(schedule);
        });
        availabilityCache.evictSpecialist(schedule.specialistId());
        notifyClients(AgendaUpdateType.SCHEDULE_REPLACED, schedule.specialistId());
        return schedule;
    }

    public ScheduleBlock createBlock(CreateScheduleBlockCommand command) {
        authorize(command.caller(), command.specialistId());
        ScheduleBlock block = ScheduleBlock.create(command.specialistId(), command.type(), command.startAt(),
                command.endAt(), command.reason(), command.caller().userId(), Instant.now())
                .requireWorkingHours(clinicZone, clinicHours.current())
                .requireAttendedTime(schedules.findBySpecialist(command.specialistId()), clinicZone);
        transaction.executeWithoutResult(status -> {
            blocks.create(block);
            eventPublisher.publishScheduleBlocked(block);
        });
        availabilityCache.evictSpecialist(block.specialistId());
        notifyClients(AgendaUpdateType.BLOCK_CREATED, block.specialistId());
        return block;
    }

    /** Releases an active block; releasing an already released block is a no-op. */
    public ScheduleBlock releaseBlock(ReleaseScheduleBlockCommand command) {
        authorize(command.caller(), command.specialistId());
        ScheduleBlock block = blocks.findById(command.blockId())
                .filter(found -> found.specialistId().equals(command.specialistId()))
                .orElseThrow(() -> new ScheduleBlockNotFoundException(command.blockId()));
        if (!block.isActive()) {
            return block;
        }
        ScheduleBlock released = block.release(Instant.now());
        transaction.executeWithoutResult(status -> {
            blocks.update(released);
            eventPublisher.publishAvailabilityChanged(released.specialistId());
        });
        availabilityCache.evictSpecialist(released.specialistId());
        notifyClients(AgendaUpdateType.BLOCK_RELEASED, released.specialistId());
        return released;
    }

    private static Set<Integer> days(WeeklySchedule schedule) {
        return schedule.slots().stream().map(slot -> slot.dayOfWeek()).collect(Collectors.toCollection(TreeSet::new));
    }

    private void notifyClients(AgendaUpdateType type, UUID specialistId) {
        agendaNotifier.notifyUpdate(new AgendaUpdate(type, specialistId, Instant.now()));
    }

    private void authorize(Caller caller, UUID specialistId) {
        Specialist specialist = specialists.findById(specialistId)
                .orElseThrow(() -> new SpecialistNotFoundException(specialistId));
        caller.requireAgendaChange(specialist);
    }
}
