package org.foraf.medp.application.usecase;

import java.util.Set;
import java.util.UUID;
import org.foraf.medp.domain.Caller;

/** {@code authUserId} may be null when the caller is an ophthalmologist: the profile then belongs to the caller. */
public record RegisterSpecialistCommand(
        Caller caller,
        UUID authUserId,
        String fullName,
        String professionalLicenseNumber,
        String contactEmail,
        Set<UUID> specialtyIds,
        Set<UUID> serviceIds,
        String bearerToken) {
}
