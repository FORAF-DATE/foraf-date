package org.foraf.medp.application.port;

import java.util.List;
import java.util.UUID;
import org.foraf.medp.domain.WeeklySchedule;

public interface WeeklyScheduleRepository {

    /** The specialist's weekly schedule; it has no slots when none was defined. */
    WeeklySchedule findBySpecialist(UUID specialistId);


    /** The weekly schedules of every specialist that has one. */
    List<WeeklySchedule> findAll();

    /**
     * Atomically replaces every weekly slot of the specialist with the given schedule.
     *
     * @throws org.foraf.medp.domain.SpecialistNotFoundException if the specialist does not exist
     */
    void replace(WeeklySchedule schedule);
}
