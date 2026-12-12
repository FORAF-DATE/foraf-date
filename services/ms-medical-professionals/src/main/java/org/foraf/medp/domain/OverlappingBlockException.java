package org.foraf.medp.domain;

import java.util.UUID;

public class OverlappingBlockException extends DomainException {

    public OverlappingBlockException(UUID specialistId) {
        super("The time range overlaps an active block of specialist " + specialistId);
    }
}
