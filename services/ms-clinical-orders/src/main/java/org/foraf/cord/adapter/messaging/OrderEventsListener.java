package org.foraf.cord.adapter.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.foraf.cord.adapter.web.OrderStreamController;
import org.springframework.amqp.core.ExchangeTypes;
import org.springframework.amqp.rabbit.annotation.Exchange;
import org.springframework.amqp.rabbit.annotation.Queue;
import org.springframework.amqp.rabbit.annotation.QueueBinding;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/** Every instance takes each event on a queue of its own, so the screens connected to any instance are told. */
@Component
class OrderEventsListener {

    static final String EXCHANGE = "clinical-orders.events";

    private final OrderStreamController screens;
    private final ObjectMapper objectMapper;

    OrderEventsListener(OrderStreamController screens, ObjectMapper objectMapper) {
        this.screens = screens;
        this.objectMapper = objectMapper;
    }

    @RabbitListener(bindings = @QueueBinding(value = @Queue, key = "order.*",
            exchange = @Exchange(name = EXCHANGE, type = ExchangeTypes.TOPIC)))
    void on(String payload) throws JsonProcessingException {
        screens.ordersChanged(objectMapper.readValue(payload, OrderEvent.class).patientId());
    }
}
