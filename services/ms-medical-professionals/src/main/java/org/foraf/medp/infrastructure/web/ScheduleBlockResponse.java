package org.foraf.medp.infrastructure.web;

import java.time.Instant;
import java.util.UUID;
import org.foraf.medp.domain.BlockStatus;
import org.foraf.medp.domain.BlockType;
import org.foraf.medp.domain.ScheduleBlock;

public record ScheduleBlockResponse(
        UUID id,
        UUID specialistId,
        BlockType blockType,
        Instant startAt,
        Instant endAt,
        String reason,
        BlockStatus status,
        UUID createdBy,
        Instant releasedAt,
        Instant createdAt,
        Instant updatedAt) {

    static ScheduleBlockResponse from(ScheduleBlock block) {
        return new ScheduleBlockResponse(block.id(), block.specialistId(), block.type(), block.startAt(),
                block.endAt(), block.reason(), block.status(), block.createdBy(), block.releasedAt(),
                block.createdAt(), block.updatedAt());
    }
}
