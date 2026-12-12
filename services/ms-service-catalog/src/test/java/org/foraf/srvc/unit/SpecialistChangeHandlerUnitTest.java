package org.foraf.srvc.unit;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.util.UUID;
import org.foraf.srvc.application.command.SpecialistChangeHandler;
import org.foraf.srvc.domain.port.out.CompatibilityCache;
import org.junit.jupiter.api.Test;

class SpecialistChangeHandlerUnitTest {

    @Test
    void aSpecialistChangeEvictsWhatWasCachedAboutIt() {
        CompatibilityCache cache = mock(CompatibilityCache.class);
        UUID specialistId = UUID.randomUUID();

        new SpecialistChangeHandler(cache).onSpecialistChanged(specialistId);

        verify(cache).evictSpecialist(specialistId);
    }
}
