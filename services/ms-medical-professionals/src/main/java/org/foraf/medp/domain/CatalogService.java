package org.foraf.medp.domain;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * The part of an ophthalmic service that MS-Service-Catalog owns and this service needs to offer slots: how long
 * it lasts, whether it can be booked, and which specialties may perform it.
 */
public record CatalogService(UUID id, int durationMinutes, boolean active, UUID specialtyId,
                             Set<UUID> compatibleSpecialtyIds) {

    public CatalogService {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(specialtyId, "specialtyId");
        if (durationMinutes < 1) {
            throw new IllegalArgumentException("The service duration must be at least one minute");
        }
        compatibleSpecialtyIds = compatibleSpecialtyIds == null ? Set.of() : Set.copyOf(compatibleSpecialtyIds);
    }

    /** A specialist may perform the service when one of their specialties is the primary or a compatible one. */
    public boolean isPerformedBy(List<Specialty> specialistSpecialties) {
        return specialistSpecialties.stream().map(Specialty::id)
                .anyMatch(id -> id.equals(specialtyId) || compatibleSpecialtyIds.contains(id));
    }
}
