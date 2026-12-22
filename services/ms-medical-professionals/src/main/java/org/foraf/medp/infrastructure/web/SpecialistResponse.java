package org.foraf.medp.infrastructure.web;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.foraf.medp.domain.Specialist;
import org.foraf.medp.domain.SpecialistStatus;

public record SpecialistResponse(
        UUID id,
        UUID authUserId,
        String fullName,
        String professionalLicenseNumber,
        String contactEmail,
        SpecialistStatus status,
        List<SpecialtyResponse> specialties,
        List<ServiceResponse> services,
        Instant createdAt,
        Instant updatedAt) {

    /** {@code name} is null when the catalog could not be asked. */
    public record SpecialtyResponse(UUID id, String name) {
    }

    /** {@code name} is null when the catalog no longer offers the service or could not be asked. */
    public record ServiceResponse(UUID id, String name) {
    }

    static SpecialistResponse from(Specialist specialist, Map<UUID, String> serviceNames,
                                   Map<UUID, String> specialtyNames) {
        return new SpecialistResponse(specialist.id(), specialist.authUserId(), specialist.fullName(),
                specialist.professionalLicenseNumber(), specialist.contactEmail(), specialist.status(),
                specialist.specialtyIds().stream()
                        .map(id -> new SpecialtyResponse(id, specialtyNames.get(id)))
                        .sorted(Comparator.comparing(SpecialtyResponse::name,
                                Comparator.nullsLast(Comparator.<String>naturalOrder())))
                        .toList(),
                specialist.serviceIds().stream()
                        .map(id -> new ServiceResponse(id, serviceNames.get(id)))
                        .sorted(Comparator.comparing(ServiceResponse::name,
                                Comparator.nullsLast(Comparator.<String>naturalOrder())))
                        .toList(),
                specialist.createdAt(), specialist.updatedAt());
    }
}
