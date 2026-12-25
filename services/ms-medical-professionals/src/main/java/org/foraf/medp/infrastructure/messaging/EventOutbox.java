package org.foraf.medp.infrastructure.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Stores an event next to the change that raised it, so that both are committed or neither is. */
@Component
public class EventOutbox {

    private final JdbcClient jdbc;
    private final ObjectMapper objectMapper;

    public EventOutbox(JdbcClient jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    /** Fails without an open transaction: an event stored on its own could announce a change that was rolled back. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void store(String routingKey, Object message) {
        insert("RABBIT", routingKey, null, message);
    }

    /** As {@link #store}, for an event that goes to a Kafka topic with the given key. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void storeForKafka(String topic, String key, Object message) {
        insert("KAFKA", topic, key, message);
    }

    private void insert(String broker, String destination, String key, Object message) {
        try {
            jdbc.sql("""
                            INSERT INTO event_outbox (broker, routing_key, message_key, payload)
                            VALUES (:broker, :destination, :key, :payload)
                            """)
                    .param("broker", broker)
                    .param("destination", destination)
                    .param("key", key)
                    .param("payload", objectMapper.writeValueAsString(message))
                    .update();
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Could not serialize the " + destination + " event", ex);
        }
    }
}
