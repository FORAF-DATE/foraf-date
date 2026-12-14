package org.foraf.srvc.infrastructure.adapter.out.messaging;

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
        try {
            jdbc.sql("INSERT INTO event_outbox (routing_key, payload) VALUES (:routingKey, :payload)")
                    .param("routingKey", routingKey)
                    .param("payload", objectMapper.writeValueAsString(message))
                    .update();
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Could not serialize the " + routingKey + " event", ex);
        }
    }
}
