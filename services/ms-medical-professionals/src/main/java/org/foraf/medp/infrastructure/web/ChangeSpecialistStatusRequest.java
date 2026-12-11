package org.foraf.medp.infrastructure.web;

import jakarta.validation.constraints.NotNull;
import org.foraf.medp.domain.SpecialistStatus;

public record ChangeSpecialistStatusRequest(@NotNull SpecialistStatus status) {
}
