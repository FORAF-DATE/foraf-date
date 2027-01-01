package org.foraf.mrec.model;

import java.time.Instant;
import java.util.UUID;

public record Addendum(UUID id, String note, boolean visibleToPatient, Instant createdAt) {
}
