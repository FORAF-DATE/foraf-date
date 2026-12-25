package org.foraf.medp.infrastructure.messaging;

import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Publishes the pending Kafka events in the order they were stored, apart from the RabbitMQ ones so that an outage of
 * one broker does not hold back the other. An event is marked as published only once the broker acknowledges it.
 */
@Component
@ConditionalOnProperty(name = "medp.schedule-events.enabled", havingValue = "true")
public class KafkaOutboxDispatcher {

    private static final Logger log = LoggerFactory.getLogger(KafkaOutboxDispatcher.class);
    private static final long SEND_TIMEOUT_SECONDS = 10;

    private final JdbcClient jdbc;
    private final KafkaOperations<String, String> kafka;
    private boolean brokerFailing;

    public KafkaOutboxDispatcher(JdbcClient jdbc, KafkaOperations<String, String> kafka) {
        this.jdbc = jdbc;
        this.kafka = kafka;
    }

    @Scheduled(fixedDelayString = "${medp.outbox.poll-interval:500ms}")
    @Transactional
    public void dispatch() {
        boolean locked = jdbc.sql("SELECT pg_try_advisory_xact_lock(hashtext('event_outbox_kafka'))")
                .query(Boolean.class).single();
        if (!locked) {
            return;
        }
        List<PendingEvent> pending = jdbc.sql("""
                        SELECT id, routing_key, message_key, payload FROM event_outbox
                        WHERE published_at IS NULL AND broker = 'KAFKA' ORDER BY id LIMIT 100
                        """)
                .query((row, number) -> new PendingEvent(row.getLong("id"), row.getString("routing_key"),
                        row.getString("message_key"), row.getString("payload")))
                .list();
        for (PendingEvent event : pending) {
            if (!publish(event)) {
                return;
            }
            jdbc.sql("UPDATE event_outbox SET published_at = now() WHERE id = :id").param("id", event.id()).update();
        }
    }

    private boolean publish(PendingEvent event) {
        try {
            kafka.send(event.topic(), event.key(), event.payload()).get(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return false;
        } catch (ExecutionException | TimeoutException | KafkaException ex) {
            if (!brokerFailing) {
                log.warn("Could not publish to {}; pending events will be retried", event.topic(), ex);
                brokerFailing = true;
            }
            return false;
        }
        brokerFailing = false;
        return true;
    }

    private record PendingEvent(long id, String topic, String key, String payload) {
    }
}
