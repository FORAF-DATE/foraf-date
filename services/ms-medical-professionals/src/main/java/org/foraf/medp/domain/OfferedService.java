package org.foraf.medp.domain;

import java.util.UUID;

/** A catalog service that the holder of a specialty can offer; owned by MS-Service-Catalog. */
public record OfferedService(UUID id, String code, String name, int durationMinutes) {
}
