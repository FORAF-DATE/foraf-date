package org.foraf.srvc.application.command;

import java.util.UUID;
import org.foraf.srvc.domain.port.in.SpecialistChangeUseCase;
import org.foraf.srvc.domain.port.out.CompatibilityCache;
import org.foraf.srvc.domain.port.out.PriceUpdateNotifier;
import org.springframework.stereotype.Service;

@Service
public class SpecialistChangeHandler implements SpecialistChangeUseCase {

    private final CompatibilityCache cache;

    private final PriceUpdateNotifier screens;

    public SpecialistChangeHandler(CompatibilityCache cache, PriceUpdateNotifier screens) {
        this.cache = cache;
        this.screens = screens;
    }

    @Override
    public void onSpecialistChanged(UUID specialistId) {
        cache.evictSpecialist(specialistId);
        // Only now does the list of specialists answer the change, so screens are told to read it again.
        screens.notifyServicesChanged();
    }
}
