package org.foraf.srvc.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** One audit log row: the action, the actor, and the service before and after the change. */
public record ServiceAuditEntry(
        UUID id,
        UUID serviceId,
        AuditAction action,
        OphthalmicService previousState,
        OphthalmicService newState,
        String performedBy,
        Instant occurredAt) {

    public ServiceAuditEntry {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(serviceId, "serviceId");
        Objects.requireNonNull(action, "action");
        Objects.requireNonNull(newState, "newState");
        Objects.requireNonNull(performedBy, "performedBy");
        Objects.requireNonNull(occurredAt, "occurredAt");
    }

    public static ServiceAuditEntry of(AuditAction action, OphthalmicService previous, OphthalmicService current,
                                       String performedBy, Instant occurredAt) {
        return new ServiceAuditEntry(UUID.randomUUID(), current.id(), action, previous, current, performedBy,
                occurredAt);
    }
}
