package org.foraf.srvc.domain.model;

import java.util.Set;
import java.util.UUID;

/** What the catalog needs to know about a specialist, as reported by MS-Medical-Professionals. */
public record SpecialistSummary(UUID id, String fullName, boolean active, Set<UUID> specialtyIds,
                                Set<UUID> serviceIds) {

    public SpecialistSummary {
        specialtyIds = specialtyIds == null ? Set.of() : Set.copyOf(specialtyIds);
        serviceIds = serviceIds == null ? Set.of() : Set.copyOf(serviceIds);
    }
}
