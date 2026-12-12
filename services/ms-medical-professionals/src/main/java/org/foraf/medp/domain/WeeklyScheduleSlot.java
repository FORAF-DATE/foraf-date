package org.foraf.medp.domain;

import java.time.LocalTime;
import java.util.Objects;
import java.util.UUID;

/** A recurring attendance window of a specialist on a day of the week (1 = Monday ... 7 = Sunday). */
public record WeeklyScheduleSlot(UUID id, UUID specialistId, int dayOfWeek, LocalTime startTime, LocalTime endTime) {

    public WeeklyScheduleSlot {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(specialistId, "specialistId");
        if (dayOfWeek < 1 || dayOfWeek > 7) {
            throw new InvalidScheduleException("Day of week must be between 1 and 7");
        }
        if (startTime == null || endTime == null) {
            throw new InvalidScheduleException("Slot start and end times are required");
        }
        if (!startTime.isBefore(endTime)) {
            throw new InvalidScheduleException("Slot start time must be before its end time");
        }
    }

    public static WeeklyScheduleSlot create(UUID specialistId, int dayOfWeek, LocalTime startTime, LocalTime endTime) {
        return new WeeklyScheduleSlot(UUID.randomUUID(), specialistId, dayOfWeek, startTime, endTime);
    }

    boolean overlaps(WeeklyScheduleSlot other) {
        return dayOfWeek == other.dayOfWeek && startTime.isBefore(other.endTime) && other.startTime.isBefore(endTime);
    }
}
