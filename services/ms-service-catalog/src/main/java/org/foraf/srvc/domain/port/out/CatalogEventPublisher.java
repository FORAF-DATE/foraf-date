package org.foraf.srvc.domain.port.out;

import org.foraf.srvc.domain.model.ServiceChangeEvent;

public interface CatalogEventPublisher {

    void publish(ServiceChangeEvent event);
}
