package org.foraf.medp.domain;

import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.IntStream;

/** The complete weekly schedule of a specialist; slots of the same day never overlap (touching is allowed). */
public record WeeklySchedule(UUID specialistId, List<WeeklyScheduleSlot> slots) {

    private static final LocalTime OPENING = LocalTime.of(8, 0);
    private static final LocalTime CLOSING = LocalTime.of(15, 0);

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

    /** The clinic attends Monday to Friday, 08:00 to 15:00: a schedule being saved must fit inside. */
    /** What a specialist attends until they deactivate days: Monday to Friday, the whole working day. */
    public static WeeklySchedule fullWeek(UUID specialistId) {
        return of(specialistId, IntStream.rangeClosed(1, 5)
                .mapToObj(day -> new SlotDefinition(day, OPENING, CLOSING))
                .toList());
    }

    public WeeklySchedule requireWorkingHours() {
        boolean outside = slots.stream().anyMatch(slot -> slot.dayOfWeek() > 5
                || slot.startTime().isBefore(OPENING) || slot.endTime().isAfter(CLOSING));
        if (outside) {
            throw new InvalidScheduleException(
                    "The schedule must be within working hours: Monday to Friday, 08:00 to 15:00");
        }
        return this;
    }

    public record SlotDefinition(int dayOfWeek, LocalTime startTime, LocalTime endTime) {
    }
}
