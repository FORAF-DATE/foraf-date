package org.foraf.srvc.domain.port.out;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import org.foraf.srvc.domain.model.SpecialistSummary;

/** Read access to the specialists owned by MS-Medical-Professionals. */
public interface SpecialistDirectory {

    /**
     * Looks a specialist up using the caller's own token. The result is empty when the specialist does not exist
     * or the caller may not see it; it fails with {@code SpecialistDirectoryUnavailableException} when
     * MS-Medical-Professionals does not answer, and with {@code SpecialistAccessDeniedException} when it
     * rejects the token.
     */
    CompletionStage<Optional<SpecialistSummary>> findSpecialist(UUID specialistId, String bearerToken);
}
