package org.foraf.appt.infrastructure.messaging;

import org.foraf.appt.application.port.AppointmentChanged;
import org.foraf.appt.infrastructure.web.BoardStreamController;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.ExchangeTypes;
import org.springframework.amqp.rabbit.annotation.Exchange;
import org.springframework.amqp.rabbit.annotation.Queue;
import org.springframework.amqp.rabbit.annotation.QueueBinding;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/** Every instance takes each change on a queue of its own, so the screens connected to any instance are told. */
@Component
class BoardChangeRelay {

    static final String EXCHANGE = "appointments.board";

    private static final Logger log = LoggerFactory.getLogger(BoardChangeRelay.class);

    private final RabbitTemplate rabbit;
    private final BoardStreamController screens;

    BoardChangeRelay(RabbitTemplate rabbit, BoardStreamController screens) {
        this.rabbit = rabbit;
        this.screens = screens;
    }

    /** `fallbackExecution`: a schedule change is announced outside a transaction. */
    @TransactionalEventListener(fallbackExecution = true)
    void announce(AppointmentChanged change) {
        try {
            rabbit.convertAndSend(EXCHANGE, "", "changed");
        } catch (AmqpException unavailable) {
            log.warn("The other instances were not told of a change: {}", unavailable.toString());
            screens.changed();
        }
    }

    @RabbitListener(bindings = @QueueBinding(value = @Queue,
            exchange = @Exchange(name = EXCHANGE, type = ExchangeTypes.FANOUT)))
    void on(String notice) {
        screens.changed();
    }
}
