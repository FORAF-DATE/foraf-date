package org.foraf.medp.domain;

import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** The complete weekly schedule of a specialist; slots of the same day never overlap (touching is allowed). */
public record WeeklySchedule(UUID specialistId, List<WeeklyScheduleSlot> slots) {

    public WeeklySchedule {
        Objects.requireNonNull(specialistId, "specialistId");
        if (slots == null) {
            throw new InvalidScheduleException("Schedule slots are required");
        }
        slots = slots.stream()
                .sorted(Comparator.comparingInt(WeeklyScheduleSlot::dayOfWeek)
                        .thenComparing(WeeklyScheduleSlot::startTime))
                .toList();
        for (int i = 1; i < slots.size(); i++) {
            WeeklyScheduleSlot previous = slots.get(i - 1);
            WeeklyScheduleSlot current = slots.get(i);
            if (previous.overlaps(current)) {
                throw new OverlappingScheduleException(current.dayOfWeek(), current.startTime(), current.endTime());
            }
        }
    }

    /** Builds a schedule from raw slot definitions, validating each slot and the day overlaps. */
    public static WeeklySchedule of(UUID specialistId, List<SlotDefinition> definitions) {
        if (definitions == null) {
            throw new InvalidScheduleException("Schedule slots are required");
        }
        return new WeeklySchedule(specialistId, definitions.stream()
                .map(definition -> WeeklyScheduleSlot.create(specialistId, definition.dayOfWeek(),
                        definition.startTime(), definition.endTime()))
                .toList());
    }

    public record SlotDefinition(int dayOfWeek, LocalTime startTime, LocalTime endTime) {
    }
}
