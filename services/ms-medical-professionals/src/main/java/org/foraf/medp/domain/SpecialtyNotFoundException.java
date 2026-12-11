package org.foraf.medp.domain;

import java.util.Collection;
import java.util.UUID;

public class SpecialtyNotFoundException extends DomainException {

    public SpecialtyNotFoundException(Collection<UUID> specialtyIds) {
        super("Specialties not found or inactive: " + specialtyIds);
    }
}
