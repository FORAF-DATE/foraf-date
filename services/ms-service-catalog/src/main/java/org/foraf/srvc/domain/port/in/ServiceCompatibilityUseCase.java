package org.foraf.srvc.domain.port.in;

import java.util.UUID;
import java.util.concurrent.CompletionStage;
import org.foraf.srvc.domain.model.CompatibilityResult;

public interface ServiceCompatibilityUseCase {

    /** Pairs a service with a specialist; {@code bearerToken} is the caller's token, relayed to the directory. */
    CompletionStage<CompatibilityResult> validate(UUID serviceId, UUID specialistId, String bearerToken);
}
