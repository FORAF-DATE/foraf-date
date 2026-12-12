package org.foraf.srvc.domain.port.out;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.foraf.srvc.domain.model.Specialty;

public interface SpecialtyRepository {

    Optional<Specialty> findById(UUID id);

    /** Lists specialties by name; inactive ones only when {@code includeInactive} is true. */
    List<Specialty> findAll(boolean includeInactive);
}
