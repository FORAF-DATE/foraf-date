package org.foraf.mrec.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.foraf.mrec.repository.Outbox.RecordEvent;
import org.foraf.mrec.stream.RecordStreamController;
import org.springframework.amqp.core.ExchangeTypes;
import org.springframework.amqp.rabbit.annotation.Exchange;
import org.springframework.amqp.rabbit.annotation.Queue;
import org.springframework.amqp.rabbit.annotation.QueueBinding;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * Every instance takes each record event on a queue of its own, which disappears with it, so the screens connected to
 * any instance are told.
 */
@Component
public class RecordEventsListener {

    public static final String EXCHANGE = "records.events";

    private final RecordStreamController screens;
    private final ObjectMapper objectMapper;

    public RecordEventsListener(RecordStreamController screens, ObjectMapper objectMapper) {
        this.screens = screens;
        this.objectMapper = objectMapper;
    }

    @RabbitListener(bindings = @QueueBinding(value = @Queue, key = "consultation.*",
            exchange = @Exchange(name = EXCHANGE, type = ExchangeTypes.TOPIC)))
    public void on(String payload) throws JsonProcessingException {
        screens.recordsChanged(objectMapper.readValue(payload, RecordEvent.class).patientId());
    }
}
