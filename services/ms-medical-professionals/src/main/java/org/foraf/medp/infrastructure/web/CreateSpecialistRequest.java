package org.foraf.medp.infrastructure.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.Set;
import java.util.UUID;

public record CreateSpecialistRequest(
        @NotNull UUID authUserId,
        @NotBlank String fullName,
        @NotBlank String professionalLicenseNumber,
        String contactEmail,
        @NotEmpty Set<@NotNull UUID> specialtyIds) {
}
