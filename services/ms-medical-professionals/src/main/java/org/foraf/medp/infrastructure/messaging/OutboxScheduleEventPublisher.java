package org.foraf.medp.infrastructure.messaging;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.foraf.medp.application.port.ScheduleEventPublisher;
import org.foraf.medp.domain.ScheduleBlock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Stores schedule events for Kafka in the transactional outbox. Where there is no Kafka broker the publication is
 * turned off and nothing is stored.
 */
@Component
public class OutboxScheduleEventPublisher implements ScheduleEventPublisher {

    static final String TOPIC = "medp.schedule.events";

    private final EventOutbox outbox;
    private final boolean enabled;

    public OutboxScheduleEventPublisher(EventOutbox outbox,
                                        @Value("${medp.schedule-events.enabled}") boolean enabled) {
        this.outbox = outbox;
        this.enabled = enabled;
    }

    @Override
    public void publishScheduleBlocked(ScheduleBlock block) {
        store(new ScheduleMessage(UUID.randomUUID(), "ScheduleBlocked", Instant.now().toString(),
                block.specialistId(), block.id(), block.startAt().toString(), block.endAt().toString(), null));
    }

    @Override
    public void publishSpecialistDeactivated(UUID specialistId, Instant deactivatedAt) {
        store(new ScheduleMessage(UUID.randomUUID(), "SpecialistDeactivated", deactivatedAt.toString(),
                specialistId, null, null, null, null));
    }

    @Override
    public void publishDaysDeactivated(UUID specialistId, Set<Integer> days) {
        store(new ScheduleMessage(UUID.randomUUID(), "DaysDeactivated", Instant.now().toString(),
                specialistId, null, null, null, days));
    }

    @Override
    public void publishAvailabilityChanged(UUID specialistId) {
        store(new ScheduleMessage(UUID.randomUUID(), "AvailabilityChanged", Instant.now().toString(),
                specialistId, null, null, null, null));
    }

    private void store(ScheduleMessage message) {
        if (enabled) {
            outbox.storeForKafka(TOPIC, message.specialistId().toString(), message);
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record ScheduleMessage(UUID eventId, String type, String occurredAt, UUID specialistId, UUID blockId,
                           String startAt, String endAt, Set<Integer> days) {
    }
}
