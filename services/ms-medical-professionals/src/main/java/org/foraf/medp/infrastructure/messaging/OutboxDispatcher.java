package org.foraf.medp.infrastructure.messaging;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitOperations;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Publishes the pending events in the order they were stored. An event is marked as published only after the broker
 * confirms it; otherwise it, and every later one, waits for the next run.
 */
@Component
public class OutboxDispatcher {

    private static final Logger log = LoggerFactory.getLogger(OutboxDispatcher.class);
    private static final long CONFIRM_TIMEOUT_MILLIS = 5_000;

    private final JdbcClient jdbc;
    private final RabbitOperations rabbit;
    private final TopicExchange exchange;
    private boolean brokerFailing;

    public OutboxDispatcher(JdbcClient jdbc, RabbitOperations rabbit, TopicExchange medpEventsExchange) {
        this.jdbc = jdbc;
        this.rabbit = rabbit;
        this.exchange = medpEventsExchange;
    }

    @Scheduled(fixedDelayString = "${medp.outbox.poll-interval:500ms}")
    @Transactional
    public void dispatch() {
        // One instance at a time, so that events keep their order and are not sent twice.
        boolean locked = jdbc.sql("SELECT pg_try_advisory_xact_lock(hashtext('event_outbox'))")
                .query(Boolean.class).single();
        if (!locked) {
            return;
        }
        List<PendingEvent> pending = jdbc.sql("""
                        SELECT id, routing_key, payload FROM event_outbox
                        WHERE published_at IS NULL AND broker = 'RABBIT' ORDER BY id LIMIT 100
                        """)
                .query((row, number) -> new PendingEvent(row.getLong("id"), row.getString("routing_key"),
                        row.getString("payload")))
                .list();
        for (PendingEvent event : pending) {
            if (!publish(event)) {
                return;
            }
            jdbc.sql("UPDATE event_outbox SET published_at = now() WHERE id = :id").param("id", event.id()).update();
        }
    }

    /** Published events are kept for a week to help diagnose deliveries. */
    @Scheduled(fixedDelayString = "${medp.outbox.purge-interval:1h}")
    @Transactional
    public void purgePublished() {
        jdbc.sql("DELETE FROM event_outbox WHERE published_at < now() - INTERVAL '7 days'").update();
    }

    private boolean publish(PendingEvent event) {
        Message message = MessageBuilder.withBody(event.payload().getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setContentEncoding(StandardCharsets.UTF_8.name())
                .build();
        try {
            rabbit.invoke(operations -> {
                operations.send(exchange.getName(), event.routingKey(), message);
                operations.waitForConfirmsOrDie(CONFIRM_TIMEOUT_MILLIS);
                return null;
            });
        } catch (AmqpException ex) {
            // Logged once per outage: this runs every few hundred milliseconds.
            if (!brokerFailing) {
                log.warn("Could not publish {}; pending events will be retried", event.routingKey(), ex);
                brokerFailing = true;
            }
            return false;
        }
        if (brokerFailing) {
            log.info("Publishing pending events again");
            brokerFailing = false;
        }
        return true;
    }

    private record PendingEvent(long id, String routingKey, String payload) {
    }
}
