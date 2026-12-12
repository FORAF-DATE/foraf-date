package org.foraf.srvc.application.query;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import org.foraf.srvc.domain.model.CompatibilityResult;
import org.foraf.srvc.domain.model.OphthalmicService;
import org.foraf.srvc.domain.model.RejectionReason;
import org.foraf.srvc.domain.policy.ServiceCompatibilityPolicy;
import org.foraf.srvc.domain.port.in.ServiceCompatibilityUseCase;
import org.foraf.srvc.domain.port.out.ServiceRepository;
import org.foraf.srvc.domain.port.out.SpecialistDirectory;
import org.springframework.stereotype.Service;

/**
 * Validates a service and specialist pair. A missing or inactive service is rejected without calling
 * MS-Medical-Professionals; otherwise the specialist is fetched asynchronously, so no thread waits on it.
 */
@Service
public class CompatibilityQueryHandler implements ServiceCompatibilityUseCase {

    private final ServiceRepository services;
    private final SpecialistDirectory specialists;

    public CompatibilityQueryHandler(ServiceRepository services, SpecialistDirectory specialists) {
        this.services = services;
        this.specialists = specialists;
    }

    @Override
    public CompletionStage<CompatibilityResult> validate(UUID serviceId, UUID specialistId, String bearerToken) {
        OphthalmicService service = services.findById(serviceId).orElse(null);
        RejectionReason rejection = ServiceCompatibilityPolicy.checkService(service).orElse(null);
        if (rejection != null) {
            return CompletableFuture.completedFuture(CompatibilityResult.rejected(rejection, service));
        }
        return specialists.findSpecialist(specialistId, bearerToken)
                .thenApply(specialist -> ServiceCompatibilityPolicy.evaluate(service, specialist.orElse(null)));
    }
}
