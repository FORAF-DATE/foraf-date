package org.foraf.medp.infrastructure.persistence;

import org.foraf.medp.application.port.WeeklyScheduleRepository;
import org.foraf.medp.domain.SpecialistNotFoundException;
import org.foraf.medp.domain.WeeklySchedule;
import org.foraf.medp.domain.WeeklyScheduleSlot;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional
public class JdbcWeeklyScheduleRepository implements WeeklyScheduleRepository {

    private final JdbcClient jdbc;

    public JdbcWeeklyScheduleRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void replace(WeeklySchedule schedule) {
        // Locking the specialist row serializes concurrent replacements of the same schedule.
        boolean exists = jdbc.sql("SELECT 1 FROM specialists WHERE id = :id FOR UPDATE")
                .param("id", schedule.specialistId())
                .query(Integer.class)
                .optional()
                .isPresent();
        if (!exists) {
            throw new SpecialistNotFoundException(schedule.specialistId());
        }
        jdbc.sql("DELETE FROM weekly_schedules WHERE specialist_id = :id")
                .param("id", schedule.specialistId())
                .update();
        for (WeeklyScheduleSlot slot : schedule.slots()) {
            jdbc.sql("""
                            INSERT INTO weekly_schedules (id, specialist_id, day_of_week, start_time, end_time)
                            VALUES (:id, :specialistId, :dayOfWeek, :startTime, :endTime)
                            """)
                    .param("id", slot.id())
                    .param("specialistId", slot.specialistId())
                    .param("dayOfWeek", slot.dayOfWeek())
                    .param("startTime", slot.startTime())
                    .param("endTime", slot.endTime())
                    .update();
        }
    }
}
