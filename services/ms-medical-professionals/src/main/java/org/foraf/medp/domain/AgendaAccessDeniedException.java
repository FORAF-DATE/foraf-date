package org.foraf.medp.domain;

import java.util.UUID;

public class AgendaAccessDeniedException extends DomainException {

    public AgendaAccessDeniedException(UUID specialistId) {
        super("Not allowed to manage the agenda of specialist " + specialistId);
    }
}
