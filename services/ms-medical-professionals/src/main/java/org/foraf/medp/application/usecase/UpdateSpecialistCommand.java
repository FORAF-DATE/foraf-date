package org.foraf.medp.application.usecase;

import java.util.Set;
import java.util.UUID;
import org.foraf.medp.domain.Caller;

public record UpdateSpecialistCommand(
        Caller caller,
        UUID specialistId,
        String fullName,
        String professionalLicenseNumber,
        String contactEmail,
        Set<UUID> specialtyIds,
        Set<UUID> serviceIds,
        String bearerToken) {
}
