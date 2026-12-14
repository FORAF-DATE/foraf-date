package org.foraf.medp.application.usecase;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import org.foraf.medp.application.port.SpecialtyServiceDirectory;
import org.foraf.medp.domain.OfferedService;
import org.springframework.stereotype.Service;

/**
 * Query side: the services covered by the specialties selected in a profile, which may not be saved yet. Nothing is
 * cached, so a service added to the catalog shows up the next time the list is read.
 */
@Service
public class SpecialtyServiceQueryHandler {

    private final SpecialtyServiceDirectory directory;

    public SpecialtyServiceQueryHandler(SpecialtyServiceDirectory directory) {
        this.directory = directory;
    }

    public List<OfferedService> find(Set<UUID> specialtyIds, String token) {
        if (specialtyIds.isEmpty()) {
            return List.of();
        }
        try {
            return directory.findBySpecialties(specialtyIds, token).toCompletableFuture().join();
        } catch (CompletionException ex) {
            if (ex.getCause() instanceof RuntimeException cause) {
                throw cause;
            }
            throw ex;
        }
    }
}
