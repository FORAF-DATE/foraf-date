package org.foraf.medp.domain;

import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.IntStream;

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

    /** What a specialist attends until they deactivate days: Monday to Friday, the whole working day. */
    public static WeeklySchedule fullWeek(UUID specialistId, ClinicHours hours) {
        return of(specialistId, IntStream.rangeClosed(1, 5)
                .mapToObj(day -> new SlotDefinition(day, hours.opening(), hours.closing()))
                .toList());
    }

    /** The clinic attends Monday to Friday, within its hours: a schedule being saved must fit inside. */
    public WeeklySchedule requireWorkingHours(ClinicHours hours) {
        boolean outside = slots.stream().anyMatch(slot -> slot.dayOfWeek() > 5
                || slot.startTime().isBefore(hours.opening()) || slot.endTime().isAfter(hours.closing()));
        if (outside) {
            throw new InvalidScheduleException("The schedule must be within working hours: " + hours);
        }
        return this;
    }

    /**
     * The schedule under new clinic hours. A slot that reached the opening or the closing time follows it; the others
     * are cut to fit, and those left without time are dropped.
     */
    public WeeklySchedule movedTo(ClinicHours previous, ClinicHours hours) {
        return of(specialistId, slots.stream()
                .map(slot -> {
                    LocalTime start = slot.startTime().equals(previous.opening()) ? hours.opening()
                            : later(slot.startTime(), hours.opening());
                    LocalTime end = slot.endTime().equals(previous.closing()) ? hours.closing()
                            : earlier(slot.endTime(), hours.closing());
                    return start.isBefore(end) ? new SlotDefinition(slot.dayOfWeek(), start, end) : null;
                })
                .filter(Objects::nonNull)
                .toList());
    }

    private static LocalTime later(LocalTime one, LocalTime other) {
        return one.isAfter(other) ? one : other;
    }

    private static LocalTime earlier(LocalTime one, LocalTime other) {
        return one.isBefore(other) ? one : other;
    }

    public record SlotDefinition(int dayOfWeek, LocalTime startTime, LocalTime endTime) {
    }
}
