package org.foraf.medp.domain;

import java.util.UUID;

/** Raised when a caller tries to register or edit a specialist profile that is not their own. */
public class ProfileAccessDeniedException extends DomainException {

    public ProfileAccessDeniedException(String message) {
        super(message);
    }

    public static ProfileAccessDeniedException forSpecialist(UUID specialistId) {
        return new ProfileAccessDeniedException("Not allowed to edit the profile of specialist " + specialistId);
    }
}
