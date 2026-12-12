package org.foraf.srvc.infrastructure.adapter.in.rest;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.Set;
import java.util.UUID;
import org.foraf.srvc.domain.model.OphthalmicService;

/** Replaces every editable field of a service. */
public record UpdateServiceRequest(
        @NotNull UUID specialtyId,
        Set<UUID> compatibleSpecialtyIds,
        @NotBlank @Size(max = OphthalmicService.CODE_MAX_LENGTH) String code,
        @NotBlank @Size(max = OphthalmicService.NAME_MAX_LENGTH) String name,
        String description,
        @NotNull Integer durationMinutes,
        @NotNull BigDecimal price,
        Boolean requiresPreparation) {
}
