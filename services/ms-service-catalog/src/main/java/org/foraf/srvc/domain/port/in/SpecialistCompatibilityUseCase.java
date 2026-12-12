package org.foraf.srvc.domain.port.in;

import java.util.List;
import java.util.UUID;
import org.foraf.srvc.domain.model.OphthalmicService;
import org.foraf.srvc.domain.model.SpecialistSummary;

public interface SpecialistCompatibilityUseCase {

    /**
     * The active specialists able to perform a service. Fails with not-found when the service is missing, or
     * inactive and {@code includeInactiveService} is false.
     */
    List<SpecialistSummary> listSpecialistsForService(UUID serviceId, boolean includeInactiveService,
                                                      String bearerToken);

    /** The active services a specialist can perform; empty when the specialist is inactive. */
    List<OphthalmicService> listServicesForSpecialist(UUID specialistId, String bearerToken);
}
