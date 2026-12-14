package org.foraf.srvc.application.command;

import org.foraf.srvc.domain.model.PriceChangedEvent;
import org.foraf.srvc.domain.model.PriceUpdate;
import org.foraf.srvc.domain.model.ServiceChangeEvent;
import org.foraf.srvc.domain.port.out.CatalogCache;
import org.foraf.srvc.domain.port.out.CatalogEventPublisher;
import org.foraf.srvc.domain.port.out.PriceUpdateNotifier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Reacts to a service or price change. The service event is stored within the transaction; caches are evicted only
 * after it commits, so a rolled-back change evicts and publishes nothing. Failures in Redis never undo the change.
 */
@Component
public class ServiceChangeDispatcher {

    private final CatalogCache cache;
    private final CatalogEventPublisher eventPublisher;

    private final PriceUpdateNotifier priceUpdates;

    public ServiceChangeDispatcher(CatalogCache cache, CatalogEventPublisher eventPublisher,
                                   PriceUpdateNotifier priceUpdates) {
        this.cache = cache;
        this.eventPublisher = eventPublisher;
        this.priceUpdates = priceUpdates;
    }

    /** Runs inside the transaction of the change, so the event is stored only if the change is. */
    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void recordServiceChange(ServiceChangeEvent event) {
        eventPublisher.publish(event);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onServiceChanged(ServiceChangeEvent event) {
        cache.evictService(event.service().id());
        priceUpdates.notifyServicesChanged();
    }

    /** Every service shows the standard price, so a price change drops all cached services. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPriceChanged(PriceChangedEvent event) {
        cache.evictPrices();
        priceUpdates.notifyUpdate(new PriceUpdate(event.price().updatedAt()));
    }
}
