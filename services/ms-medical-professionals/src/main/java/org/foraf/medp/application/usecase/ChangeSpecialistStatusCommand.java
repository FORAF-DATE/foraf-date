package org.foraf.medp.application.usecase;

import java.util.UUID;
import org.foraf.medp.domain.SpecialistStatus;

public record ChangeSpecialistStatusCommand(UUID specialistId, SpecialistStatus status) {
}
