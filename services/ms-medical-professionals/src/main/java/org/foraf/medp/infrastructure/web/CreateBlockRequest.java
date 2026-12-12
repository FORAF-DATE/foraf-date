package org.foraf.medp.infrastructure.web;

import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import org.foraf.medp.domain.BlockType;

public record CreateBlockRequest(
        @NotNull Instant startAt,
        @NotNull Instant endAt,
        @NotNull BlockType blockType,
        String reason) {
}
