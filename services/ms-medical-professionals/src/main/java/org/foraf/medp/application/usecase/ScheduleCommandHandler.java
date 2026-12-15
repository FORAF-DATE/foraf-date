package org.foraf.medp.application.usecase;

import java.time.Instant;
import java.util.UUID;
import org.foraf.medp.application.port.AgendaUpdateNotifier;
import org.foraf.medp.application.port.AvailabilityCache;
import org.foraf.medp.application.port.AvailabilityEventPublisher;
import org.foraf.medp.application.port.ScheduleBlockRepository;
import org.foraf.medp.application.port.SpecialistRepository;
import org.foraf.medp.application.port.WeeklyScheduleRepository;
import org.foraf.medp.domain.AgendaUpdate;
import org.foraf.medp.domain.AgendaUpdateType;
import org.foraf.medp.domain.AvailabilityBlockedEvent;
import org.foraf.medp.domain.AvailabilityUpdatedEvent;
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
    private final AvailabilityEventPublisher eventPublisher;
    private final AgendaUpdateNotifier agendaNotifier;
    private final TransactionOperations transaction;

    public ScheduleCommandHandler(SpecialistRepository specialists, WeeklyScheduleRepository schedules,
                                  ScheduleBlockRepository blocks, AvailabilityCache availabilityCache,
                                  AvailabilityEventPublisher eventPublisher, AgendaUpdateNotifier agendaNotifier,
                                  TransactionOperations transaction) {
        this.specialists = specialists;
        this.schedules = schedules;
        this.blocks = blocks;
        this.availabilityCache = availabilityCache;
        this.eventPublisher = eventPublisher;
        this.agendaNotifier = agendaNotifier;
        this.transaction = transaction;
    }

    /** Replaces the whole weekly schedule; an empty list clears it. */
    public WeeklySchedule replaceWeeklySchedule(ReplaceWeeklyScheduleCommand command) {
        authorize(command.caller(), command.specialistId());
        WeeklySchedule schedule = WeeklySchedule.of(command.specialistId(), command.slots());
        transaction.executeWithoutResult(status -> {
            schedules.replace(schedule);
            eventPublisher.publishUpdated(AvailabilityUpdatedEvent.allDates(schedule.specialistId()));
        });
        availabilityCache.evictSpecialist(schedule.specialistId());
        notifyClients(AgendaUpdateType.SCHEDULE_REPLACED, schedule.specialistId());
        return schedule;
    }

    public ScheduleBlock createBlock(CreateScheduleBlockCommand command) {
        authorize(command.caller(), command.specialistId());
        ScheduleBlock block = ScheduleBlock.create(command.specialistId(), command.type(), command.startAt(),
                command.endAt(), command.reason(), command.caller().userId(), Instant.now());
        transaction.executeWithoutResult(status -> {
            blocks.create(block);
            eventPublisher.publishBlocked(new AvailabilityBlockedEvent(block.specialistId(), block.id(),
                    block.startAt(), block.endAt(), block.reason()));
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
            eventPublisher.publishUpdated(AvailabilityUpdatedEvent.range(released.specialistId(),
                    released.startAt(), released.endAt()));
        });
        availabilityCache.evictSpecialist(released.specialistId());
        notifyClients(AgendaUpdateType.BLOCK_RELEASED, released.specialistId());
        return released;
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
