package org.foraf.srvc.infrastructure.adapter.out.persistence;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import org.foraf.srvc.domain.model.OphthalmicService;
import org.foraf.srvc.domain.model.ServiceAuditEntry;
import org.foraf.srvc.domain.port.out.ServiceAuditRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Stores each audit entry with JSON snapshots of the service before and after the change. */
@Repository
public class JdbcServiceAuditRepository implements ServiceAuditRepository {

    private final JdbcClient jdbc;
    private final ObjectMapper objectMapper;

    public JdbcServiceAuditRepository(JdbcClient jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    @Override
    public void record(ServiceAuditEntry entry) {
        jdbc.sql("""
                INSERT INTO service_audit_log (id, service_id, action, previous_state, new_state, performed_by,
                    occurred_at)
                VALUES (:id, :serviceId, :action, CAST(:previousState AS jsonb), CAST(:newState AS jsonb),
                    :performedBy, :occurredAt)
                """)
                .param("id", entry.id())
                .param("serviceId", entry.serviceId())
                .param("action", entry.action().name())
                .param("previousState", snapshot(entry.previousState()))
                .param("newState", snapshot(entry.newState()))
                .param("performedBy", entry.performedBy())
                .param("occurredAt", Timestamp.from(entry.occurredAt()))
                .update();
    }

    private String snapshot(OphthalmicService service) {
        if (service == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(service);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Unable to serialize the service audit snapshot", exception);
        }
    }
}
