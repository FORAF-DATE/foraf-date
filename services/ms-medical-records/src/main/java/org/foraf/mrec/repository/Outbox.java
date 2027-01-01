package org.foraf.mrec.repository;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.UUID;
import org.foraf.mrec.model.Consultation;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Events waiting to be published, written in the same transaction as the change they tell about. */
@Repository
public class Outbox {

    private final JdbcClient jdbc;
    private final ObjectMapper objectMapper;

    public Outbox(JdbcClient jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    /** Events carry identifiers only, never clinical text. */
    public record RecordEvent(UUID eventId, UUID consultationId, UUID appointmentId, UUID patientId,
                              Instant occurredAt) {
    }

    public void add(String type, Consultation consultation) {
        RecordEvent event = new RecordEvent(UUID.randomUUID(), consultation.id(), consultation.appointmentId(),
                consultation.patientId(), Instant.now());
        try {
            jdbc.sql("INSERT INTO outbox_events (id, type, payload) VALUES (:id, :type, :payload::jsonb)")
                    .param("id", event.eventId())
                    .param("type", type)
                    .param("payload", objectMapper.writeValueAsString(event))
                    .update();
        } catch (JsonProcessingException impossible) {
            throw new IllegalStateException("The event cannot be written", impossible);
        }
    }
}
