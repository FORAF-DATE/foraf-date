package org.foraf.medp.domain;

import java.util.UUID;

public class SpecialistAlreadyRegisteredException extends DomainException {

    public SpecialistAlreadyRegisteredException(UUID authUserId) {
        super("A specialist is already registered for auth user " + authUserId);
    }
}
