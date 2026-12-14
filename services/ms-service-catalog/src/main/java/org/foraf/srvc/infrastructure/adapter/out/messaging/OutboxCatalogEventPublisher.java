package org.foraf.srvc.infrastructure.adapter.out.messaging;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.foraf.srvc.domain.model.OphthalmicService;
import org.foraf.srvc.domain.model.ServiceChangeEvent;
import org.foraf.srvc.domain.port.out.CatalogEventPublisher;
import org.foraf.srvc.infrastructure.config.CorrelationIdFilter;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

/**
 * Publishes catalog events to the {@code ophthalmology.catalog.events} exchange. Each message carries the full
 * service state, so consumers can keep a local copy without calling back. Messages go through the
 * transactional outbox.
 */
@Component
public class OutboxCatalogEventPublisher implements CatalogEventPublisher {

    private final EventOutbox outbox;

    public OutboxCatalogEventPublisher(EventOutbox outbox) {
        this.outbox = outbox;
    }

    @Override
    public void publish(ServiceChangeEvent event) {
        String eventName = event.type().eventName();
        ServiceEventMessage message = new ServiceEventMessage(event.eventId(), eventName,
                event.occurredAt().toString(), MDC.get(CorrelationIdFilter.MDC_KEY), ServiceState.from(event.service()));
        outbox.store(eventName, message);
    }

    record ServiceEventMessage(UUID eventId, String eventType, String occurredAt, String correlationId,
                               ServiceState service) {
    }

    record ServiceState(UUID id, UUID specialtyId, List<UUID> compatibleSpecialtyIds, String code, String name, String description,
                        int durationMinutes, BigDecimal price, boolean requiresPreparation, boolean active,
                        String updatedAt) {

        static ServiceState from(OphthalmicService service) {
            return new ServiceState(service.id(), service.specialtyId(),
                    service.compatibleSpecialtyIds().stream().sorted().toList(), service.code(), service.name(),
                    service.description(), service.durationMinutes(), service.price(),
                    service.requiresPreparation(), service.active(), service.updatedAt().toString());
        }
    }
}
