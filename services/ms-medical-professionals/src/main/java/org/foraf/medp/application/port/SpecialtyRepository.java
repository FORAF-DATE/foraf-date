package org.foraf.medp.application.port;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.foraf.medp.domain.Specialty;

public interface SpecialtyRepository {

    List<Specialty> findByIds(Collection<UUID> ids);
}
