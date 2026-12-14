package org.foraf.medp.infrastructure.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.Set;
import java.util.UUID;

public record CreateSpecialistRequest(
        /** Required for administrators; ignored when omitted by an ophthalmologist, whose own account is used. */
        UUID authUserId,
        @NotBlank String fullName,
        @NotBlank String professionalLicenseNumber,
        String contactEmail,
        @NotEmpty Set<@NotNull UUID> specialtyIds,
        /** Omitted keeps the current selection; empty means every service of the specialties. */
        Set<@NotNull UUID> serviceIds) {
}
