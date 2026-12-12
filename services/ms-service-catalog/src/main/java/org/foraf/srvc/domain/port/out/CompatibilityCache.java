package org.foraf.srvc.domain.port.out;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.foraf.srvc.domain.model.SpecialistSummary;

/**
 * Cache of the service/specialist compatibility lists. Reads never fail: an unavailable cache is a miss, and a
 * failed write or eviction is ignored.
 */
public interface CompatibilityCache {

    Optional<List<SpecialistSummary>> findSpecialistsForService(UUID serviceId);

    void saveSpecialistsForService(UUID serviceId, List<SpecialistSummary> specialists);

    Optional<List<UUID>> findServiceIdsForSpecialist(UUID specialistId);

    void saveServiceIdsForSpecialist(UUID specialistId, List<UUID> serviceIds);

    /** Evicts what depends on a specialist: its own service list and every service's specialist list. */
    void evictSpecialist(UUID specialistId);
}
