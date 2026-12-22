package org.foraf.medp.application.usecase;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import org.foraf.medp.application.port.SpecialtyDirectory;
import org.foraf.medp.domain.Specialty;
import org.springframework.stereotype.Service;

/** Query side: the specialties of MS-Service-Catalog, read on behalf of the caller and never stored here. */
@Service
public class SpecialtyQueryHandler {

    private final SpecialtyDirectory directory;

    public SpecialtyQueryHandler(SpecialtyDirectory directory) {
        this.directory = directory;
    }

    /** The specialties with the given ids, active or not; ids the catalog does not know are absent. */
    public List<Specialty> find(Collection<UUID> ids, String token) {
        if (ids.isEmpty()) {
            return List.of();
        }
        try {
            return directory.findByIds(ids, token).toCompletableFuture().join();
        } catch (CompletionException ex) {
            if (ex.getCause() instanceof RuntimeException cause) {
                throw cause;
            }
            throw ex;
        }
    }
}
