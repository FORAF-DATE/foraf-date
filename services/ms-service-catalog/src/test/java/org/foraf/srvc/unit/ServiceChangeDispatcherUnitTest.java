package org.foraf.srvc.unit;

import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;

import java.math.BigDecimal;
import org.foraf.srvc.application.command.ServiceChangeDispatcher;
import org.foraf.srvc.domain.model.OphthalmicService;
import org.foraf.srvc.domain.model.PriceChangedEvent;
import org.foraf.srvc.domain.model.PriceUpdate;
import org.foraf.srvc.domain.model.ServiceChangeEvent;
import org.foraf.srvc.domain.model.ServiceChangeType;
import org.foraf.srvc.domain.model.StandardPrice;
import org.foraf.srvc.domain.port.out.CatalogCache;
import org.foraf.srvc.domain.port.out.CatalogEventPublisher;
import org.foraf.srvc.domain.port.out.PriceUpdateNotifier;
import org.junit.jupiter.api.Test;

class ServiceChangeDispatcherUnitTest {

    @Test
    void evictsTheCacheAndThenPublishesTheEvent() {
        CatalogCache cache = mock(CatalogCache.class);
        CatalogEventPublisher publisher = mock(CatalogEventPublisher.class);
        OphthalmicService service = TestData.service();
        ServiceChangeEvent event = ServiceChangeEvent.of(ServiceChangeType.UPDATED, service, TestData.NOW);

        new ServiceChangeDispatcher(cache, publisher, mock(PriceUpdateNotifier.class)).onServiceChanged(event);

        var order = inOrder(cache, publisher);
        order.verify(cache).evictService(service.id());
        order.verify(publisher).publish(event);
    }

    @Test
    void evictsTheCacheBeforeAnnouncingANewPriceSoThatReadersSeeIt() {
        CatalogCache cache = mock(CatalogCache.class);
        PriceUpdateNotifier notifier = mock(PriceUpdateNotifier.class);
        StandardPrice price = new StandardPrice(BigDecimal.TEN, "rosa", TestData.NOW);

        new ServiceChangeDispatcher(cache, mock(CatalogEventPublisher.class), notifier)
                .onPriceChanged(new PriceChangedEvent(price));

        var order = inOrder(cache, notifier);
        order.verify(cache).evictPrices();
        order.verify(notifier).notifyUpdate(new PriceUpdate(TestData.NOW));
    }
}
