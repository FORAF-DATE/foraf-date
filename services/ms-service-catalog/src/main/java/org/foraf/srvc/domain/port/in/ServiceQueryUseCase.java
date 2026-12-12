package org.foraf.srvc.domain.port.in;

import java.util.List;
import java.util.UUID;
import org.foraf.srvc.domain.model.OphthalmicService;
import org.foraf.srvc.domain.model.Specialty;

public interface ServiceQueryUseCase {

    /** Returns the service, or fails with not-found when it is inactive and {@code includeInactive} is false. */
    OphthalmicService getService(UUID serviceId, boolean includeInactive);

    List<OphthalmicService> listServices(boolean includeInactive);

    List<Specialty> listSpecialties(boolean includeInactive);
}
