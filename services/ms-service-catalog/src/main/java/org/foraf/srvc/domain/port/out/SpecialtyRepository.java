package org.foraf.srvc.domain.port.out;

import java.util.List;
import org.foraf.srvc.domain.model.Specialty;

public interface SpecialtyRepository {

    /** Lists specialties by name; inactive ones only when {@code includeInactive} is true. */
    List<Specialty> findAll(boolean includeInactive);
}
