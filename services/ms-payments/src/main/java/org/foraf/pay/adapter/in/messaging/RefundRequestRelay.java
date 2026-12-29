package org.foraf.pay.adapter.in.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.foraf.pay.config.MessagingConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Turns each requested refund into a job. It reads this service's own events, which the outbox never loses, and Kafka
 * repeats the message while RabbitMQ does not take the job.
 */
@Component
class RefundRequestRelay {

    private static final Logger log = LoggerFactory.getLogger(RefundRequestRelay.class);

    private final RabbitTemplate rabbit;
    private final ObjectMapper json;

    RefundRequestRelay(RabbitTemplate rabbit, ObjectMapper json) {
        this.rabbit = rabbit;
        this.json = json;
    }

    @KafkaListener(topics = MessagingConfig.PAYMENT_EVENTS_TOPIC)
    void receive(String message) {
        try {
            var event = json.readTree(message);
            if ("RefundRequested".equals(event.path("type").asText())) {
                rabbit.convertAndSend(MessagingConfig.REFUND_QUEUE, event.path("paymentId").asText());
            }
        } catch (JsonProcessingException unreadable) {
            log.error("A payment event could not be read", unreadable);
        }
    }
}
