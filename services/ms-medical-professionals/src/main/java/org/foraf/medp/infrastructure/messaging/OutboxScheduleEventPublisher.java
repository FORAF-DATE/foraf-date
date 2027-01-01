package org.foraf.medp.infrastructure.messaging;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.foraf.medp.application.port.ScheduleEventPublisher;
import org.foraf.medp.domain.ClinicHours;
import org.foraf.medp.domain.ScheduleBlock;
import org.foraf.medp.domain.WeeklySchedule;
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
                block.specialistId(), block.id(), block.startAt().toString(), block.endAt().toString(), null, null, null,
                null, null));
    }

    @Override
    public void publishSpecialistDeactivated(UUID specialistId, Instant deactivatedAt) {
        store(new ScheduleMessage(UUID.randomUUID(), "SpecialistDeactivated", deactivatedAt.toString(),
                specialistId, null, null, null, null, null, null, null, null));
    }

    @Override
    public void publishDaysDeactivated(UUID specialistId, Set<Integer> days) {
        store(new ScheduleMessage(UUID.randomUUID(), "DaysDeactivated", Instant.now().toString(),
                specialistId, null, null, null, days, null, null, null, null));
    }

    @Override
    public void publishAvailabilityChanged(UUID specialistId) {
        store(new ScheduleMessage(UUID.randomUUID(), "AvailabilityChanged", Instant.now().toString(),
                specialistId, null, null, null, null, null, null, null, null));
    }

    @Override
    public void publishHoursChanged(WeeklySchedule schedule) {
        List<Window> windows = schedule.slots().stream()
                .map(slot -> new Window(slot.dayOfWeek(), slot.startTime().toString(), slot.endTime().toString()))
                .toList();
        store(new ScheduleMessage(UUID.randomUUID(), "HoursChanged", Instant.now().toString(),
                schedule.specialistId(), null, null, null, null, windows, null, null, null));
    }

    @Override
    public void publishClinicHoursChanged(ClinicHours hours) {
        store(new ScheduleMessage(UUID.randomUUID(), "ClinicHoursChanged", Instant.now().toString(),
                null, null, null, null, null, null, null, null, hours.closing().toString()));
    }

    @Override
    public void publishServicesChanged(UUID specialistId, Set<UUID> serviceIds) {
        store(new ScheduleMessage(UUID.randomUUID(), "ServicesChanged", Instant.now().toString(),
                specialistId, null, null, null, null, null, serviceIds, null, null));
    }

    @Override
    public void publishServiceDeactivated(UUID serviceId) {
        store(new ScheduleMessage(UUID.randomUUID(), "ServiceDeactivated", Instant.now().toString(),
                null, null, null, null, null, null, null, serviceId, null));
    }

    private void store(ScheduleMessage message) {
        if (enabled) {
            UUID key = message.specialistId() != null ? message.specialistId() : message.serviceId();
            outbox.storeForKafka(TOPIC, key != null ? key.toString() : "clinic", message);
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record ScheduleMessage(UUID eventId, String type, String occurredAt, UUID specialistId, UUID blockId,
                           String startAt, String endAt, Set<Integer> days, List<Window> windows, Set<UUID> serviceIds,
                           UUID serviceId, String closing) {
    }

    record Window(int dayOfWeek, String startTime, String endTime) {
    }
}
