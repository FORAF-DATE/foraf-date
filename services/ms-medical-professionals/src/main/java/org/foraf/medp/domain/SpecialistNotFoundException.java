package org.foraf.medp.domain;

import java.util.UUID;

public class SpecialistNotFoundException extends DomainException {

    public SpecialistNotFoundException(UUID specialistId) {
        super("Specialist " + specialistId + " not found");
    }

    private SpecialistNotFoundException(String message) {
        super(message);
    }

    public static SpecialistNotFoundException forAccount(UUID authUserId) {
        return new SpecialistNotFoundException("No specialist profile is registered for account " + authUserId);
    }
}
