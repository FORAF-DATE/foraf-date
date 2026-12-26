package org.foraf.appt.infrastructure.messaging;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sends the pending events of the outbox in the order they were written. A row is marked only after the broker has
 * stored it, so delivery is at least once and consumers have to ignore repeated event ids.
 */
@Component
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);

    private final JdbcClient jdbc;
    private final KafkaTemplate<String, String> kafka;

    public OutboxPublisher(JdbcClient jdbc, KafkaTemplate<String, String> kafka) {
        this.jdbc = jdbc;
        this.kafka = kafka;
    }

    private record PendingEvent(UUID id, String topic, String eventKey, String payload) {
    }

    /** Rows locked by another instance are skipped. It stops at the first failure to keep the order. */
    @Scheduled(fixedDelayString = "PT2S")
    @Transactional
    public void publishPending() {
        List<PendingEvent> pending = jdbc.sql("""
                SELECT id, topic, event_key, payload::text AS payload FROM outbox_events
                WHERE published_at IS NULL ORDER BY created_at LIMIT 50 FOR UPDATE SKIP LOCKED
                """)
                .query(PendingEvent.class)
                .list();
        for (PendingEvent event : pending) {
            if (!send(event)) {
                jdbc.sql("UPDATE outbox_events SET attempts = attempts + 1 WHERE id = :id")
                        .param("id", event.id())
                        .update();
                return;
            }
            jdbc.sql("UPDATE outbox_events SET published_at = now(), attempts = attempts + 1 WHERE id = :id")
                    .param("id", event.id())
                    .update();
        }
    }

    private boolean send(PendingEvent event) {
        try {
            kafka.send(event.topic(), event.eventKey(), event.payload()).get(10, TimeUnit.SECONDS);
            return true;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException | KafkaException failure) {
            log.warn("The event {} could not be published", event.id(), failure);
        }
        return false;
    }
}
