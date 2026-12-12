package org.foraf.srvc.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** A committed change to a service, carrying its full state after the change. */
public record ServiceChangeEvent(UUID eventId, ServiceChangeType type, OphthalmicService service,
                                 Instant occurredAt) {

    public ServiceChangeEvent {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(service, "service");
        Objects.requireNonNull(occurredAt, "occurredAt");
    }

    public static ServiceChangeEvent of(ServiceChangeType type, OphthalmicService service, Instant occurredAt) {
        return new ServiceChangeEvent(UUID.randomUUID(), type, service, occurredAt);
    }
}
