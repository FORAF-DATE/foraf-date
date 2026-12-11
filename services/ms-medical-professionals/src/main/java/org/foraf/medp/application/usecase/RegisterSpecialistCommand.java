package org.foraf.medp.application.usecase;

import java.util.Set;
import java.util.UUID;

public record RegisterSpecialistCommand(
        UUID authUserId,
        String fullName,
        String professionalLicenseNumber,
        String contactEmail,
        Set<UUID> specialtyIds) {
}
