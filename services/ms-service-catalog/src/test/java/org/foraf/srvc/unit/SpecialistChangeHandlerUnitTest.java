package org.foraf.srvc.unit;

import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;

import java.util.UUID;
import org.foraf.srvc.application.command.SpecialistChangeHandler;
import org.foraf.srvc.domain.port.out.CompatibilityCache;
import org.foraf.srvc.domain.port.out.PriceUpdateNotifier;
import org.junit.jupiter.api.Test;

class SpecialistChangeHandlerUnitTest {

    @Test
    void aSpecialistChangeEvictsWhatWasCachedAboutItBeforeTellingTheScreens() {
        CompatibilityCache cache = mock(CompatibilityCache.class);
        PriceUpdateNotifier screens = mock(PriceUpdateNotifier.class);
        UUID specialistId = UUID.randomUUID();

        new SpecialistChangeHandler(cache, screens).onSpecialistChanged(specialistId);

        var order = inOrder(cache, screens);
        order.verify(cache).evictSpecialist(specialistId);
        order.verify(screens).notifyServicesChanged();
    }
}
