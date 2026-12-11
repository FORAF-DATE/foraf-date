package org.foraf.medp.domain;

import java.util.UUID;

public class SpecialistNotFoundException extends DomainException {

    public SpecialistNotFoundException(UUID specialistId) {
        super("Specialist " + specialistId + " not found");
    }
}
