package org.foraf.medp.infrastructure.messaging;

import java.util.UUID;
import org.foraf.medp.application.port.AvailabilityEventPublisher;
import org.foraf.medp.domain.AvailabilityBlockedEvent;
import org.foraf.medp.domain.AvailabilityUpdatedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

/** Publishes availability events to the {@code medp.events} exchange; a broker outage never fails the caller. */
@Component
public class RabbitAvailabilityEventPublisher implements AvailabilityEventPublisher {

    static final String BLOCKED_ROUTING_KEY = "medp.availability.blocked";
    static final String UPDATED_ROUTING_KEY = "medp.availability.updated";

    private static final Logger log = LoggerFactory.getLogger(RabbitAvailabilityEventPublisher.class);

    private final RabbitTemplate rabbitTemplate;
    private final TopicExchange exchange;

    public RabbitAvailabilityEventPublisher(RabbitTemplate rabbitTemplate, TopicExchange medpEventsExchange) {
        this.rabbitTemplate = rabbitTemplate;
        this.exchange = medpEventsExchange;
    }

    @Override
    public void publishBlocked(AvailabilityBlockedEvent event) {
        send(BLOCKED_ROUTING_KEY, event.specialistId(), new BlockedMessage(event.specialistId(), event.blockId(),
                event.startAt().toString(), event.endAt().toString(), event.reason()));
    }

    @Override
    public void publishUpdated(AvailabilityUpdatedEvent event) {
        DateRange range = event.affectedFrom() == null ? null
                : new DateRange(event.affectedFrom().toString(), event.affectedTo().toString());
        send(UPDATED_ROUTING_KEY, event.specialistId(), new UpdatedMessage(event.specialistId(), range));
    }

    private void send(String routingKey, UUID specialistId, Object message) {
        try {
            rabbitTemplate.convertAndSend(exchange.getName(), routingKey, message);
        } catch (AmqpException ex) {
            log.error("Could not publish {} for specialist {}", routingKey, specialistId, ex);
        }
    }

    record BlockedMessage(UUID specialistId, UUID blockId, String startAt, String endAt, String reason) {
    }

    record UpdatedMessage(UUID specialistId, DateRange affectedDateRange) {
    }

    record DateRange(String startAt, String endAt) {
    }
}
