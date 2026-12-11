package org.foraf.medp.domain;

import java.time.Instant;
import java.util.UUID;

/** Raised when a specialist moves between {@code ACTIVE} and {@code INACTIVE}. */
public record SpecialistStatusChangedEvent(UUID specialistId, SpecialistStatus status, Instant changedAt) {
}
