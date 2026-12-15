package org.foraf.medp.domain;

import java.util.UUID;

/** Raised when a caller tries to register, edit, or read a specialist profile that is not their own. */
public class ProfileAccessDeniedException extends DomainException {

    public ProfileAccessDeniedException(String message) {
        super(message);
    }

    public static ProfileAccessDeniedException forReading(UUID specialistId) {
        return new ProfileAccessDeniedException("Not allowed to read the profile of specialist " + specialistId);
    }

    public static ProfileAccessDeniedException forDeactivated(UUID specialistId) {
        return new ProfileAccessDeniedException("The profile of specialist " + specialistId
                + " is deactivated and cannot be edited until an administrator reactivates it");
    }

    public static ProfileAccessDeniedException forSpecialist(UUID specialistId) {
        return new ProfileAccessDeniedException("Not allowed to edit the profile of specialist " + specialistId);
    }
}
