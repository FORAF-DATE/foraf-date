package org.foraf.medp.infrastructure.messaging;

import java.util.List;
import java.util.UUID;
import org.foraf.medp.application.port.SpecialistEventPublisher;
import org.foraf.medp.domain.SpecialistSpecialtiesChangedEvent;
import org.foraf.medp.domain.SpecialistStatusChangedEvent;
import org.springframework.stereotype.Component;

/** Publishes specialist events to the {@code medp.events} exchange; through the transactional outbox. */
@Component
public class OutboxSpecialistEventPublisher implements SpecialistEventPublisher {

    static final String STATUS_CHANGED_ROUTING_KEY = "medp.specialist.status.changed";
    static final String SPECIALTIES_CHANGED_ROUTING_KEY = "medp.specialist.specialties.changed";

    private final EventOutbox outbox;

    public OutboxSpecialistEventPublisher(EventOutbox outbox) {
        this.outbox = outbox;
    }

    @Override
    public void publishStatusChanged(SpecialistStatusChangedEvent event) {
        StatusChangedMessage message = new StatusChangedMessage(event.specialistId(), event.status().name(),
                event.changedAt().toString());
        outbox.store(STATUS_CHANGED_ROUTING_KEY, message);
    }

    @Override
    public void publishSpecialtiesChanged(SpecialistSpecialtiesChangedEvent event) {
        List<UUID> specialtyIds = event.specialtyIds().stream().sorted().toList();
        SpecialtiesChangedMessage message = new SpecialtiesChangedMessage(event.specialistId(), specialtyIds,
                event.changedAt().toString());
        outbox.store(SPECIALTIES_CHANGED_ROUTING_KEY, message);
    }

    record SpecialtiesChangedMessage(UUID specialistId, List<UUID> specialtyIds, String changedAt) {
    }

    record StatusChangedMessage(UUID specialistId, String status, String changedAt) {
    }
}
