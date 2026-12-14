package org.foraf.srvc.application.query;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import org.foraf.srvc.domain.exception.ServiceNotFoundException;
import org.foraf.srvc.domain.exception.SpecialistNotFoundException;
import org.foraf.srvc.domain.model.OphthalmicService;
import org.foraf.srvc.domain.model.SpecialistSummary;
import org.foraf.srvc.domain.policy.ServiceCompatibilityPolicy;
import org.foraf.srvc.domain.port.in.SpecialistCompatibilityUseCase;
import org.foraf.srvc.domain.port.out.CompatibilityCache;
import org.foraf.srvc.domain.port.out.ServiceRepository;
import org.foraf.srvc.domain.port.out.SpecialistDirectory;
import org.springframework.stereotype.Service;

/**
 * Cache-aside reads of the service/specialist compatibility. On a miss the specialists come from
 * MS-Medical-Professionals with the caller's token; only active specialists and active services are cached, so
 * a cached answer is the same for every role.
 */
@Service
public class SpecialistCompatibilityQueryHandler implements SpecialistCompatibilityUseCase {

    private final ServiceRepository services;
    private final SpecialistDirectory specialists;
    private final CompatibilityCache cache;

    public SpecialistCompatibilityQueryHandler(ServiceRepository services, SpecialistDirectory specialists,
                                               CompatibilityCache cache) {
        this.services = services;
        this.specialists = specialists;
        this.cache = cache;
    }

    @Override
    public List<SpecialistSummary> listSpecialistsForService(UUID serviceId, boolean includeInactiveService,
                                                             String bearerToken) {
        OphthalmicService service = services.findById(serviceId)
                .filter(found -> includeInactiveService || found.active())
                .orElseThrow(() -> new ServiceNotFoundException(serviceId));
        List<SpecialistSummary> cached = cache.findSpecialistsForService(serviceId).orElse(null);
        if (cached != null) {
            return cached;
        }
        Set<UUID> specialtyIds = new LinkedHashSet<>();
        specialtyIds.add(service.specialtyId());
        specialtyIds.addAll(service.compatibleSpecialtyIds());
        List<CompletableFuture<List<SpecialistSummary>>> lookups = specialtyIds.stream()
                .map(specialtyId -> specialists.findActiveBySpecialty(specialtyId, bearerToken).toCompletableFuture())
                .toList();
        Map<UUID, SpecialistSummary> byId = new LinkedHashMap<>();
        for (CompletableFuture<List<SpecialistSummary>> lookup : lookups) {
            for (SpecialistSummary specialist : await(lookup)) {
                if (specialist.active() && ServiceCompatibilityPolicy.isSelected(service, specialist)) {
                    byId.putIfAbsent(specialist.id(), specialist);
                }
            }
        }
        List<SpecialistSummary> result = new ArrayList<>(byId.values());
        result.sort(Comparator.comparing(SpecialistSummary::fullName, String.CASE_INSENSITIVE_ORDER));
        if (service.active()) {
            cache.saveSpecialistsForService(serviceId, result);
        }
        return result;
    }

    @Override
    public List<OphthalmicService> listServicesForSpecialist(UUID specialistId, String bearerToken) {
        List<UUID> cachedIds = cache.findServiceIdsForSpecialist(specialistId).orElse(null);
        if (cachedIds != null) {
            return activeServices().stream().filter(service -> cachedIds.contains(service.id())).toList();
        }
        SpecialistSummary specialist = await(specialists.findSpecialist(specialistId, bearerToken))
                .orElseThrow(() -> new SpecialistNotFoundException(specialistId));
        if (!specialist.active()) {
            return List.of();
        }
        List<OphthalmicService> compatible = activeServices().stream()
                .filter(service -> ServiceCompatibilityPolicy.matches(service, specialist.specialtyIds())
                        && ServiceCompatibilityPolicy.isSelected(service, specialist))
                .toList();
        cache.saveServiceIdsForSpecialist(specialistId, compatible.stream().map(OphthalmicService::id).toList());
        return compatible;
    }

    private List<OphthalmicService> activeServices() {
        return services.findAll(false);
    }

    /** Waits for a lookup that is already bounded by the client's time limit, surfacing its real failure. */
    private static <T> T await(CompletionStage<T> stage) {
        try {
            return stage.toCompletableFuture().join();
        } catch (CompletionException exception) {
            if (exception.getCause() instanceof RuntimeException cause) {
                throw cause;
            }
            throw exception;
        }
    }
}
