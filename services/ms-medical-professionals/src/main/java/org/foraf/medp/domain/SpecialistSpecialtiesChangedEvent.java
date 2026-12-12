package org.foraf.medp.domain;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/** Raised when the set of specialties of a specialist changes; {@code specialtyIds} is the new set. */
public record SpecialistSpecialtiesChangedEvent(UUID specialistId, Set<UUID> specialtyIds, Instant changedAt) {
}
