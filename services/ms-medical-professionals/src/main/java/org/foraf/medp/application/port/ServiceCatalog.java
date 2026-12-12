package org.foraf.medp.application.port;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import org.foraf.medp.domain.CatalogService;

/** Reads the services owned by MS-Service-Catalog. */
public interface ServiceCatalog {

    /**
     * Looks the service up. An empty result means the catalog reports it as not available, which covers both an
     * unknown and an inactive service.
     *
     * <p>The stage fails with {@link org.foraf.medp.domain.ServiceCatalogUnavailableException} when the catalog
     * cannot be reached and no recent data about the service is known.
     */
    CompletionStage<Optional<CatalogService>> findService(UUID serviceId);
}
