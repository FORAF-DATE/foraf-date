package org.foraf.medp.application.port;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import org.foraf.medp.domain.OfferedService;

/** Asks MS-Service-Catalog which services a set of specialties covers. */
public interface SpecialtyServiceDirectory {

    /**
     * The active services of any of those specialties, sorted by name, read on behalf of the token's owner.
     *
     * <p>The stage fails with {@link org.foraf.medp.domain.ServiceCatalogUnavailableException} when the catalog
     * cannot be reached.
     */
    CompletionStage<List<OfferedService>> findBySpecialties(Set<UUID> specialtyIds, String token);
}
