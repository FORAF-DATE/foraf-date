package org.foraf.medp.domain;

import java.time.Instant;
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
