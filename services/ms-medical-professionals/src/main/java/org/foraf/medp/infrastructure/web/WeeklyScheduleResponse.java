package org.foraf.medp.infrastructure.web;

import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import org.foraf.medp.domain.WeeklySchedule;

public record WeeklyScheduleResponse(UUID specialistId, List<SlotResponse> schedules) {

    public record SlotResponse(UUID id, int dayOfWeek, LocalTime startTime, LocalTime endTime) {
    }

    static WeeklyScheduleResponse from(WeeklySchedule schedule) {
        return new WeeklyScheduleResponse(schedule.specialistId(), schedule.slots().stream()
                .map(slot -> new SlotResponse(slot.id(), slot.dayOfWeek(), slot.startTime(), slot.endTime()))
                .toList());
    }
}
