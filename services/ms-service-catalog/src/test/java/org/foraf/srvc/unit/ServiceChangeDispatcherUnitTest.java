package org.foraf.srvc.unit;

import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;

import org.foraf.srvc.application.command.ServiceChangeDispatcher;
import org.foraf.srvc.domain.model.OphthalmicService;
import org.foraf.srvc.domain.model.ServiceChangeEvent;
import org.foraf.srvc.domain.model.ServiceChangeType;
import org.foraf.srvc.domain.port.out.CatalogCache;
import org.foraf.srvc.domain.port.out.CatalogEventPublisher;
import org.junit.jupiter.api.Test;

class ServiceChangeDispatcherUnitTest {

    @Test
    void evictsTheCacheAndThenPublishesTheEvent() {
        CatalogCache cache = mock(CatalogCache.class);
        CatalogEventPublisher publisher = mock(CatalogEventPublisher.class);
        OphthalmicService service = TestData.service();
        ServiceChangeEvent event = ServiceChangeEvent.of(ServiceChangeType.UPDATED, service, TestData.NOW);

        new ServiceChangeDispatcher(cache, publisher).onServiceChanged(event);

        var order = inOrder(cache, publisher);
        order.verify(cache).evictService(service.id());
        order.verify(publisher).publish(event);
    }
}
