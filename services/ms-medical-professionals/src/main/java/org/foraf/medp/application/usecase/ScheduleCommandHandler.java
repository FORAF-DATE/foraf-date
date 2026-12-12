package org.foraf.medp.application.usecase;

import java.time.Instant;
import java.util.UUID;
import org.foraf.medp.application.port.AvailabilityCache;
import org.foraf.medp.application.port.AvailabilityEventPublisher;
import org.foraf.medp.application.port.ScheduleBlockRepository;
import org.foraf.medp.application.port.SpecialistRepository;
import org.foraf.medp.application.port.WeeklyScheduleRepository;
import org.foraf.medp.domain.AvailabilityBlockedEvent;
import org.foraf.medp.domain.AvailabilityUpdatedEvent;
import org.foraf.medp.domain.Caller;
import org.foraf.medp.domain.ScheduleBlock;
import org.foraf.medp.domain.ScheduleBlockNotFoundException;
import org.foraf.medp.domain.Specialist;
import org.foraf.medp.domain.SpecialistNotFoundException;
import org.foraf.medp.domain.WeeklySchedule;
import org.springframework.stereotype.Service;

/**
 * Command side for agendas. Every operation first checks that the specialist exists and that the caller may
 * manage that agenda, then validates the payload. Once a change is persisted, the specialist availability cache
 * is evicted and the matching availability event is published.
 */
@Service
public class ScheduleCommandHandler {

    private final SpecialistRepository specialists;
    private final WeeklyScheduleRepository schedules;
    private final ScheduleBlockRepository blocks;
    private final AvailabilityCache availabilityCache;
    private final AvailabilityEventPublisher eventPublisher;

    public ScheduleCommandHandler(SpecialistRepository specialists, WeeklyScheduleRepository schedules,
                                  ScheduleBlockRepository blocks, AvailabilityCache availabilityCache,
                                  AvailabilityEventPublisher eventPublisher) {
        this.specialists = specialists;
        this.schedules = schedules;
        this.blocks = blocks;
        this.availabilityCache = availabilityCache;
        this.eventPublisher = eventPublisher;
    }

    /** Replaces the whole weekly schedule; an empty list clears it. */
    public WeeklySchedule replaceWeeklySchedule(ReplaceWeeklyScheduleCommand command) {
        authorize(command.caller(), command.specialistId());
        WeeklySchedule schedule = WeeklySchedule.of(command.specialistId(), command.slots());
        schedules.replace(schedule);
        availabilityCache.evictSpecialist(schedule.specialistId());
        eventPublisher.publishUpdated(AvailabilityUpdatedEvent.allDates(schedule.specialistId()));
        return schedule;
    }

    public ScheduleBlock createBlock(CreateScheduleBlockCommand command) {
        authorize(command.caller(), command.specialistId());
        ScheduleBlock block = ScheduleBlock.create(command.specialistId(), command.type(), command.startAt(),
                command.endAt(), command.reason(), command.caller().userId(), Instant.now());
        blocks.create(block);
        availabilityCache.evictSpecialist(block.specialistId());
        eventPublisher.publishBlocked(new AvailabilityBlockedEvent(block.specialistId(), block.id(),
                block.startAt(), block.endAt(), block.reason()));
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
        blocks.update(released);
        availabilityCache.evictSpecialist(released.specialistId());
        eventPublisher.publishUpdated(AvailabilityUpdatedEvent.range(released.specialistId(),
                released.startAt(), released.endAt()));
        return released;
    }

    private void authorize(Caller caller, UUID specialistId) {
        Specialist specialist = specialists.findById(specialistId)
                .orElseThrow(() -> new SpecialistNotFoundException(specialistId));
        caller.requireAgendaAccess(specialist);
    }
}
