package org.foraf.srvc.infrastructure.adapter.in.rest;

import java.util.UUID;
import org.foraf.srvc.domain.model.Specialty;

public record SpecialtyResponse(UUID id, String code, String name, String description, boolean active) {

    static SpecialtyResponse from(Specialty specialty) {
        return new SpecialtyResponse(specialty.id(), specialty.code(), specialty.name(), specialty.description(),
                specialty.active());
    }
}
