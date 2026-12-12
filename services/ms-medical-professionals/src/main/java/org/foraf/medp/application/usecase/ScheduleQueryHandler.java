package org.foraf.medp.application.usecase;

import java.util.List;
import java.util.UUID;
import org.foraf.medp.application.port.ScheduleBlockRepository;
import org.foraf.medp.application.port.SpecialistRepository;
import org.foraf.medp.application.port.WeeklyScheduleRepository;
import org.foraf.medp.domain.BlockStatus;
import org.foraf.medp.domain.Caller;
import org.foraf.medp.domain.ScheduleBlock;
import org.foraf.medp.domain.Specialist;
import org.foraf.medp.domain.SpecialistNotFoundException;
import org.foraf.medp.domain.WeeklySchedule;
import org.springframework.stereotype.Service;

/**
 * Query side for agendas. Reading follows the same rule as writing: the specialist must exist, and only an admin
 * or the owning ophthalmologist may see the weekly schedule and the blocks.
 */
@Service
public class ScheduleQueryHandler {

    private final SpecialistRepository specialists;
    private final WeeklyScheduleRepository schedules;
    private final ScheduleBlockRepository blocks;

    public ScheduleQueryHandler(SpecialistRepository specialists, WeeklyScheduleRepository schedules,
                                ScheduleBlockRepository blocks) {
        this.specialists = specialists;
        this.schedules = schedules;
        this.blocks = blocks;
    }

    /** The weekly schedule; it has no slots when none was defined. */
    public WeeklySchedule weeklySchedule(Caller caller, UUID specialistId) {
        authorize(caller, specialistId);
        return schedules.findBySpecialist(specialistId);
    }

    /** The blocks ordered by start date; a {@code null} status returns active and released ones. */
    public List<ScheduleBlock> blocks(Caller caller, UUID specialistId, BlockStatus status) {
        authorize(caller, specialistId);
        return blocks.findBySpecialist(specialistId, status);
    }

    private void authorize(Caller caller, UUID specialistId) {
        Specialist specialist = specialists.findById(specialistId)
                .orElseThrow(() -> new SpecialistNotFoundException(specialistId));
        caller.requireAgendaAccess(specialist);
    }
}
