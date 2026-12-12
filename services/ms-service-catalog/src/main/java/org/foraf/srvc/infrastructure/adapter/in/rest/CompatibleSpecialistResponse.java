package org.foraf.srvc.infrastructure.adapter.in.rest;

import java.util.List;
import java.util.UUID;
import org.foraf.srvc.domain.model.SpecialistSummary;

public record CompatibleSpecialistResponse(UUID id, String fullName, List<UUID> specialtyIds) {

    static CompatibleSpecialistResponse from(SpecialistSummary specialist) {
        return new CompatibleSpecialistResponse(specialist.id(), specialist.fullName(),
                specialist.specialtyIds().stream().sorted().toList());
    }
}
