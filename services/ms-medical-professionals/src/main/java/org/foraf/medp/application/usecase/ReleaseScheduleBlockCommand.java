package org.foraf.medp.application.usecase;

import java.util.UUID;
import org.foraf.medp.domain.Caller;

public record ReleaseScheduleBlockCommand(Caller caller, UUID specialistId, UUID blockId) {
}
