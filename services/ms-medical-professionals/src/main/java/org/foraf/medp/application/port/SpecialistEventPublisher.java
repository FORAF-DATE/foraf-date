package org.foraf.medp.application.port;

import org.foraf.medp.domain.SpecialistStatusChangedEvent;

public interface SpecialistEventPublisher {

    void publishStatusChanged(SpecialistStatusChangedEvent event);
}
