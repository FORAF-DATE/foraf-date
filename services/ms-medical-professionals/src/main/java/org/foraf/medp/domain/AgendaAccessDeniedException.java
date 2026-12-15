package org.foraf.medp.domain;

import java.util.UUID;

public class AgendaAccessDeniedException extends DomainException {

    private AgendaAccessDeniedException(String message) {
        super(message);
    }

    public AgendaAccessDeniedException(UUID specialistId) {
        this("Not allowed to manage the agenda of specialist " + specialistId);
    }

    public static AgendaAccessDeniedException forDeactivated(UUID specialistId) {
        return new AgendaAccessDeniedException("The agenda of specialist " + specialistId
                + " is deactivated and cannot be changed until an administrator reactivates the profile");
    }
}
