package org.foraf.srvc.domain.port.out;

import java.util.UUID;

public interface CatalogCache {

    /** Evicts the cached active-services list and the cached entry of the given service. */
    void evictService(UUID serviceId);

    /** Evicts the cached active-services list and every cached service, whose price changed. */
    void evictPrices();
}
