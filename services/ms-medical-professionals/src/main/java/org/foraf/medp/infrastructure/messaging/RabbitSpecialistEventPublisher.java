package org.foraf.medp.infrastructure.messaging;

import java.util.UUID;
import org.foraf.medp.application.port.SpecialistEventPublisher;
import org.foraf.medp.domain.SpecialistStatusChangedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

/** Publishes specialist events to the {@code medp.events} exchange; a broker outage never fails the caller. */
@Component
public class RabbitSpecialistEventPublisher implements SpecialistEventPublisher {

    static final String STATUS_CHANGED_ROUTING_KEY = "medp.specialist.status.changed";

    private static final Logger log = LoggerFactory.getLogger(RabbitSpecialistEventPublisher.class);

    private final RabbitTemplate rabbitTemplate;
    private final TopicExchange exchange;

    public RabbitSpecialistEventPublisher(RabbitTemplate rabbitTemplate, TopicExchange medpEventsExchange) {
        this.rabbitTemplate = rabbitTemplate;
        this.exchange = medpEventsExchange;
    }

    @Override
    public void publishStatusChanged(SpecialistStatusChangedEvent event) {
        StatusChangedMessage message = new StatusChangedMessage(event.specialistId(), event.status().name(),
                event.changedAt().toString());
        try {
            rabbitTemplate.convertAndSend(exchange.getName(), STATUS_CHANGED_ROUTING_KEY, message);
        } catch (AmqpException ex) {
            log.error("Could not publish {} for specialist {}", STATUS_CHANGED_ROUTING_KEY, event.specialistId(), ex);
        }
    }

    record StatusChangedMessage(UUID specialistId, String status, String changedAt) {
    }
}
