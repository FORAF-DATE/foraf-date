package org.foraf.srvc.domain.exception;

import java.util.UUID;

/** The specialty does not exist or is not active. */
public class SpecialtyNotFoundException extends DomainException {

    public SpecialtyNotFoundException(UUID specialtyId) {
        super("Specialty " + specialtyId + " was not found or is not active");
    }
}
