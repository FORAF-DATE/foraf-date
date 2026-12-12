package org.foraf.medp.application.port;

import org.foraf.medp.domain.WeeklySchedule;

public interface WeeklyScheduleRepository {

    /**
     * Atomically replaces every weekly slot of the specialist with the given schedule.
     *
     * @throws org.foraf.medp.domain.SpecialistNotFoundException if the specialist does not exist
     */
    void replace(WeeklySchedule schedule);
}
