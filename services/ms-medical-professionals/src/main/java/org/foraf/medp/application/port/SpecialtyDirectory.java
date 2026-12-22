package org.foraf.medp.application.port;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import org.foraf.medp.domain.Specialty;

/** Reads the specialties owned by MS-Service-Catalog on behalf of the caller. */
public interface SpecialtyDirectory {

    /**
     * The specialties with the given ids, active or not; every specialty when no id is given. Ids the catalog does not
     * know are simply absent from the result.
     *
     * <p>The stage fails with {@link org.foraf.medp.domain.ServiceCatalogUnavailableException} when the catalog
     * cannot be reached.
     */
    CompletionStage<List<Specialty>> findByIds(Collection<UUID> ids, String token);
}
