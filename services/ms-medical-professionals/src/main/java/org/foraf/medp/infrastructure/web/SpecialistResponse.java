package org.foraf.medp.infrastructure.web;

import java.time.Instant;
import java.util.List;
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
        Instant createdAt,
        Instant updatedAt) {

    public record SpecialtyResponse(UUID id, String name) {
    }

    static SpecialistResponse from(Specialist specialist) {
        return new SpecialistResponse(specialist.id(), specialist.authUserId(), specialist.fullName(),
                specialist.professionalLicenseNumber(), specialist.contactEmail(), specialist.status(),
                specialist.specialties().stream()
                        .map(specialty -> new SpecialtyResponse(specialty.id(), specialty.name())).toList(),
                specialist.createdAt(), specialist.updatedAt());
    }
}
