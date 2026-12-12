package org.foraf.srvc.infrastructure.adapter.out.messaging;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.foraf.srvc.domain.model.OphthalmicService;
import org.foraf.srvc.domain.model.ServiceChangeEvent;
import org.foraf.srvc.domain.port.out.CatalogEventPublisher;
import org.foraf.srvc.infrastructure.config.CorrelationIdFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

/**
 * Publishes catalog events to the {@code ophthalmology.catalog.events} exchange. Each message carries the full
 * service state, so consumers can keep a local copy without calling back; a broker outage is logged and never
 * fails the caller.
 */
@Component
public class RabbitCatalogEventPublisher implements CatalogEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(RabbitCatalogEventPublisher.class);

    private final RabbitTemplate rabbitTemplate;
    private final TopicExchange exchange;

    public RabbitCatalogEventPublisher(RabbitTemplate rabbitTemplate, TopicExchange catalogEventsExchange) {
        this.rabbitTemplate = rabbitTemplate;
        this.exchange = catalogEventsExchange;
    }

    @Override
    public void publish(ServiceChangeEvent event) {
        String eventName = event.type().eventName();
        ServiceEventMessage message = new ServiceEventMessage(event.eventId(), eventName,
                event.occurredAt().toString(), MDC.get(CorrelationIdFilter.MDC_KEY), ServiceState.from(event.service()));
        try {
            rabbitTemplate.convertAndSend(exchange.getName(), eventName, message);
        } catch (AmqpException exception) {
            log.error("Could not publish {} for service {}", eventName, event.service().id(), exception);
        }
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
