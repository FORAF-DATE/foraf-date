package org.foraf.cord.adapter.messaging;

import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sends the pending events of the outbox in the order they were written. A row is marked only after the broker has
 * confirmed it, so delivery is at least once.
 */
@Component
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);

    private final JdbcClient jdbc;
    private final RabbitTemplate rabbit;

    public OutboxPublisher(JdbcClient jdbc, RabbitTemplate rabbit) {
        this.jdbc = jdbc;
        this.rabbit = rabbit;
    }

    private record PendingEvent(UUID id, String type, String payload) {
    }

    /** Rows locked by another instance are skipped. It stops at the first failure to keep the order. */
    @Scheduled(fixedDelayString = "PT1S")
    @Transactional
    public void publishPending() {
        List<PendingEvent> pending = jdbc.sql("""
                SELECT id, type, payload::text AS payload FROM outbox_events
                WHERE published_at IS NULL ORDER BY created_at LIMIT 50 FOR UPDATE SKIP LOCKED
                """)
                .query(PendingEvent.class)
                .list();
        for (PendingEvent event : pending) {
            try {
                rabbit.invoke(channel -> {
                    channel.convertAndSend(OrderEventsListener.EXCHANGE, event.type(), event.payload());
                    channel.waitForConfirmsOrDie(5000);
                    return null;
                });
            } catch (AmqpException failure) {
                log.warn("The event {} could not be published", event.id(), failure);
                return;
            }
            jdbc.sql("UPDATE outbox_events SET published_at = now() WHERE id = :id").param("id", event.id())
                    .update();
        }
    }
}
