package org.foraf.medp.infrastructure.messaging;

import java.util.UUID;
import org.foraf.medp.application.port.AvailabilityEventPublisher;
import org.foraf.medp.domain.AvailabilityBlockedEvent;
import org.foraf.medp.domain.AvailabilityUpdatedEvent;
import org.springframework.stereotype.Component;

/** Publishes availability events to the {@code medp.events} exchange; through the transactional outbox. */
@Component
public class OutboxAvailabilityEventPublisher implements AvailabilityEventPublisher {

    static final String BLOCKED_ROUTING_KEY = "medp.availability.blocked";
    static final String UPDATED_ROUTING_KEY = "medp.availability.updated";

    private final EventOutbox outbox;

    public OutboxAvailabilityEventPublisher(EventOutbox outbox) {
        this.outbox = outbox;
    }

    @Override
    public void publishBlocked(AvailabilityBlockedEvent event) {
        outbox.store(BLOCKED_ROUTING_KEY, new BlockedMessage(event.specialistId(), event.blockId(),
                event.startAt().toString(), event.endAt().toString(), event.reason()));
    }

    @Override
    public void publishUpdated(AvailabilityUpdatedEvent event) {
        DateRange range = event.affectedFrom() == null ? null
                : new DateRange(event.affectedFrom().toString(), event.affectedTo().toString());
        outbox.store(UPDATED_ROUTING_KEY, new UpdatedMessage(event.specialistId(), range));
    }

    record BlockedMessage(UUID specialistId, UUID blockId, String startAt, String endAt, String reason) {
    }

    record UpdatedMessage(UUID specialistId, DateRange affectedDateRange) {
    }

    record DateRange(String startAt, String endAt) {
    }
}
