package org.foraf.medp.application.usecase;

import java.util.UUID;
import org.foraf.medp.domain.SpecialistStatus;

/** Directory filters; a {@code null} value means "any". */
public record ListSpecialistsQuery(UUID specialtyId, SpecialistStatus status) {
}
