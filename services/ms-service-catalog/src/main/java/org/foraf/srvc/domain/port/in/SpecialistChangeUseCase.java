package org.foraf.srvc.domain.port.in;

import java.util.UUID;

public interface SpecialistChangeUseCase {

    /** Reacts to a change of a specialist's status or specialties by dropping what was cached about it and telling open screens. */
    void onSpecialistChanged(UUID specialistId);
}
