package org.foraf.srvc.domain.exception;

import java.util.UUID;

/** MS-Medical-Professionals has no specialist with this id, or hides it from the caller. */
public class SpecialistNotFoundException extends DomainException {

    public SpecialistNotFoundException(UUID specialistId) {
        super("Specialist " + specialistId + " was not found");
    }
}
