package org.foraf.medp.application.usecase;

import java.time.Instant;
import java.util.UUID;
import org.foraf.medp.application.port.ScheduleBlockRepository;
import org.foraf.medp.application.port.SpecialistRepository;
import org.foraf.medp.application.port.WeeklyScheduleRepository;
import org.foraf.medp.domain.Caller;
import org.foraf.medp.domain.ScheduleBlock;
import org.foraf.medp.domain.ScheduleBlockNotFoundException;
import org.foraf.medp.domain.Specialist;
import org.foraf.medp.domain.SpecialistNotFoundException;
import org.foraf.medp.domain.WeeklySchedule;
import org.springframework.stereotype.Service;

/**
 * Command side for agendas. Every operation first checks that the specialist exists and that the caller may
 * manage that agenda, then validates the payload.
 */
@Service
public class ScheduleCommandHandler {

    private final SpecialistRepository specialists;
    private final WeeklyScheduleRepository schedules;
    private final ScheduleBlockRepository blocks;

    public ScheduleCommandHandler(SpecialistRepository specialists, WeeklyScheduleRepository schedules,
                                  ScheduleBlockRepository blocks) {
        this.specialists = specialists;
        this.schedules = schedules;
        this.blocks = blocks;
    }

    /** Replaces the whole weekly schedule; an empty list clears it. */
    public WeeklySchedule replaceWeeklySchedule(ReplaceWeeklyScheduleCommand command) {
        authorize(command.caller(), command.specialistId());
        WeeklySchedule schedule = WeeklySchedule.of(command.specialistId(), command.slots());
        schedules.replace(schedule);
        return schedule;
    }

    public ScheduleBlock createBlock(CreateScheduleBlockCommand command) {
        authorize(command.caller(), command.specialistId());
        ScheduleBlock block = ScheduleBlock.create(command.specialistId(), command.type(), command.startAt(),
                command.endAt(), command.reason(), command.caller().userId(), Instant.now());
        blocks.create(block);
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
        return released;
    }

    private void authorize(Caller caller, UUID specialistId) {
        Specialist specialist = specialists.findById(specialistId)
                .orElseThrow(() -> new SpecialistNotFoundException(specialistId));
        caller.requireAgendaAccess(specialist);
    }
}
