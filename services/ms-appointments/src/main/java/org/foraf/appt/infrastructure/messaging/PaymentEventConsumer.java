package org.foraf.appt.infrastructure.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.foraf.appt.application.command.PaymentStatusHandler;
import org.foraf.appt.domain.PaymentStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** Applies the payment events of MS-Payments. */
@Component
public class PaymentEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(PaymentEventConsumer.class);

    private final PaymentStatusHandler payments;
    private final ObjectMapper json;

    public PaymentEventConsumer(PaymentStatusHandler payments, ObjectMapper json) {
        this.payments = payments;
        this.json = json;
    }

    record PaymentEvent(UUID eventId, UUID appointmentId, PaymentStatus status) {
    }

    /** A message that cannot be read is dropped; any other failure is retried until it can be applied. */
    @KafkaListener(topics = "payments.events", groupId = "ms-appointments")
    public void receive(String message) {
        PaymentEvent event;
        try {
            event = json.readerFor(PaymentEvent.class)
                    .without(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .readValue(message);
        } catch (JsonProcessingException unreadable) {
            log.error("A payment event could not be read", unreadable);
            return;
        }
        if (event.eventId() == null || event.appointmentId() == null || event.status() == null) {
            log.error("A payment event is incomplete");
            return;
        }
        payments.statusChanged(event.eventId(), event.appointmentId(), event.status());
    }
}
