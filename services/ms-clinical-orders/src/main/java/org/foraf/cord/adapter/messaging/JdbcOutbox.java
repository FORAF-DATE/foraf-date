package org.foraf.cord.adapter.messaging;

import java.time.Instant;
import java.util.UUID;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.foraf.cord.domain.ClinicalOrder;
import org.foraf.cord.usecase.port.OrderEvents;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcOutbox implements OrderEvents {

    private final JdbcClient jdbc;
    private final ObjectMapper objectMapper;

    JdbcOutbox(JdbcClient jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    @Override
    public void add(String type, ClinicalOrder order) {
        addFor(type, order, order.specialistId());
    }

    @Override
    public void addFor(String type, ClinicalOrder order, UUID specialistId) {
        OrderEvent event = new OrderEvent(UUID.randomUUID(), order.id(), order.patientId(), specialistId,
                Instant.now());
        try {
            jdbc.sql("INSERT INTO outbox_events (id, type, payload) VALUES (:id, :type, :payload::jsonb)")
                    .param("id", event.eventId()).param("type", type)
                    .param("payload", objectMapper.writeValueAsString(event))
                    .update();
        } catch (JsonProcessingException impossible) {
            throw new IllegalStateException("The event cannot be written", impossible);
        }
    }
}
