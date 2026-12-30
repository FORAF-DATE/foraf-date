package org.foraf.medp.infrastructure.messaging;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.UUID;
import org.foraf.medp.application.port.AvailabilityCache;
import org.foraf.medp.application.port.ScheduleEventPublisher;
import org.foraf.medp.application.port.ServiceCatalog;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionOperations;

class CatalogServiceEventConsumerUnitTest {

    private final ScheduleEventPublisher appointments = mock(ScheduleEventPublisher.class);
    private final CatalogServiceEventConsumer consumer = new CatalogServiceEventConsumer(
            mock(AvailabilityCache.class), mock(ServiceCatalog.class), appointments,
            TransactionOperations.withoutTransaction());

    @Test
    void tellsAppointmentsWhenAServiceIsDeactivated() {
        UUID id = UUID.randomUUID();

        consumer.evictSharedSlots(event(id, false));

        verify(appointments).publishServiceDeactivated(id);
    }

    @Test
    void saysNothingWhenAServiceIsActivated() {
        UUID id = UUID.randomUUID();

        consumer.evictSharedSlots(event(id, true));

        verify(appointments, never()).publishServiceDeactivated(id);
    }

    private static CatalogServiceEventConsumer.ServiceEvent event(UUID id, boolean active) {
        return new CatalogServiceEventConsumer.ServiceEvent(
                new CatalogServiceEventConsumer.ServiceEvent.Service(id, active));
    }
}
