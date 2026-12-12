package org.foraf.srvc.application.command;

import java.util.UUID;
import org.foraf.srvc.domain.port.in.SpecialistChangeUseCase;
import org.foraf.srvc.domain.port.out.CompatibilityCache;
import org.springframework.stereotype.Service;

@Service
public class SpecialistChangeHandler implements SpecialistChangeUseCase {

    private final CompatibilityCache cache;

    public SpecialistChangeHandler(CompatibilityCache cache) {
        this.cache = cache;
    }

    @Override
    public void onSpecialistChanged(UUID specialistId) {
        cache.evictSpecialist(specialistId);
    }
}
