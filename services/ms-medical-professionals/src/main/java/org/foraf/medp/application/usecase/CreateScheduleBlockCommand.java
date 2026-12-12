package org.foraf.medp.application.usecase;

import java.time.Instant;
import java.util.UUID;
import org.foraf.medp.domain.BlockType;
import org.foraf.medp.domain.Caller;

public record CreateScheduleBlockCommand(Caller caller, UUID specialistId, BlockType type, Instant startAt,
                                         Instant endAt, String reason) {
}
