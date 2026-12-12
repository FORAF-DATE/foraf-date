package org.foraf.srvc.domain.port.out;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import org.foraf.srvc.domain.model.SpecialistSummary;

/**
 * Read access to the specialists owned by MS-Medical-Professionals, using the caller's own token. Every lookup
 * fails with {@code SpecialistDirectoryUnavailableException} when MS-Medical-Professionals does not answer, and
 * with {@code SpecialistAccessDeniedException} when it rejects the token.
 */
public interface SpecialistDirectory {

    /** The specialist, or empty when it does not exist or the caller may not see it. */
    CompletionStage<Optional<SpecialistSummary>> findSpecialist(UUID specialistId, String bearerToken);

    /** The active specialists holding the given specialty. */
    CompletionStage<List<SpecialistSummary>> findActiveBySpecialty(UUID specialtyId, String bearerToken);
}
