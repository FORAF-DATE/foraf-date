package org.foraf.medp.application.port;

import org.foraf.medp.domain.AvailabilityBlockedEvent;
import org.foraf.medp.domain.AvailabilityUpdatedEvent;

public interface AvailabilityEventPublisher {

    void publishBlocked(AvailabilityBlockedEvent event);

    void publishUpdated(AvailabilityUpdatedEvent event);
}
