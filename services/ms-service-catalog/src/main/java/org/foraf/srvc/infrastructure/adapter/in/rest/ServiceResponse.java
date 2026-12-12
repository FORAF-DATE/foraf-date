package org.foraf.srvc.infrastructure.adapter.in.rest;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.foraf.srvc.domain.model.OphthalmicService;

public record ServiceResponse(
        UUID id,
        UUID specialtyId,
        String code,
        String name,
        String description,
        int durationMinutes,
        BigDecimal price,
        boolean requiresPreparation,
        boolean active,
        Instant createdAt,
        Instant updatedAt) {

    static ServiceResponse from(OphthalmicService service) {
        return new ServiceResponse(service.id(), service.specialtyId(), service.code(), service.name(),
                service.description(), service.durationMinutes(), service.price(), service.requiresPreparation(),
                service.active(), service.createdAt(), service.updatedAt());
    }
}
