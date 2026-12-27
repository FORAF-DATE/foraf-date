package org.foraf.medp.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Objects;
import java.util.UUID;

/** A temporary block of a specialist agenda over {@code [startAt, endAt)}; released blocks stop applying. */
public record ScheduleBlock(
        UUID id,
        UUID specialistId,
        BlockType type,
        Instant startAt,
        Instant endAt,
        String reason,
        BlockStatus status,
        UUID createdBy,
        Instant releasedAt,
        Instant createdAt,
        Instant updatedAt) {

    public ScheduleBlock {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(specialistId, "specialistId");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(createdBy, "createdBy");
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(updatedAt, "updatedAt");
        if (type == null) {
            throw new InvalidBlockException("Block type is required");
        }
        if (startAt == null || endAt == null) {
            throw new InvalidBlockException("Block start and end are required");
        }
        if (!startAt.isBefore(endAt)) {
            throw new InvalidBlockException("Block start must be before its end");
        }
        if ((status == BlockStatus.RELEASED) != (releasedAt != null)) {
            throw new InvalidBlockException("Only released blocks have a release date");
        }
        reason = reason == null || reason.isBlank() ? null : reason.trim();
    }

    /** Creates an active block. */
    public static ScheduleBlock create(UUID specialistId, BlockType type, Instant startAt, Instant endAt,
                                       String reason, UUID createdBy, Instant now) {
        return new ScheduleBlock(UUID.randomUUID(), specialistId, type, startAt, endAt, reason,
                BlockStatus.ACTIVE, createdBy, null, now, now);
    }

    /** A block being created must start and end on a weekday, between 08:00 and 15:00 of the clinic. */
    public ScheduleBlock requireWorkingHours(ZoneId clinicZone) {
        if (outsideWorkingHours(startAt.atZone(clinicZone)) || outsideWorkingHours(endAt.atZone(clinicZone))) {
            throw new InvalidBlockException(
                    "The block must be within working hours: Monday to Friday, 08:00 to 15:00");
        }
        return this;
    }

    private static boolean outsideWorkingHours(ZonedDateTime moment) {
        LocalTime time = moment.toLocalTime();
        return moment.getDayOfWeek().getValue() > 5 || time.isBefore(LocalTime.of(8, 0))
                || time.isAfter(LocalTime.of(15, 0));
    }

    /** A block being created must take away at least part of a range the specialist attends. */
    public ScheduleBlock requireAttendedTime(WeeklySchedule schedule, ZoneId clinicZone) {
        LocalDate last = endAt.atZone(clinicZone).toLocalDate();
        for (LocalDate date = startAt.atZone(clinicZone).toLocalDate(); !date.isAfter(last); date = date.plusDays(1)) {
            for (WeeklyScheduleSlot slot : schedule.slots()) {
                if (slot.dayOfWeek() == date.getDayOfWeek().getValue()
                        && date.atTime(slot.startTime()).atZone(clinicZone).toInstant().isBefore(endAt)
                        && date.atTime(slot.endTime()).atZone(clinicZone).toInstant().isAfter(startAt)) {
                    return this;
                }
            }
        }
        throw new InvalidBlockException("The block is outside the hours the specialist attends");
    }

    /** Releases the block; releasing an already released block returns it unchanged. */
    public ScheduleBlock release(Instant now) {
        if (!isActive()) {
            return this;
        }
        return new ScheduleBlock(id, specialistId, type, startAt, endAt, reason, BlockStatus.RELEASED, createdBy,
                now, createdAt, now);
    }

    public boolean isActive() {
        return status == BlockStatus.ACTIVE;
    }
}
