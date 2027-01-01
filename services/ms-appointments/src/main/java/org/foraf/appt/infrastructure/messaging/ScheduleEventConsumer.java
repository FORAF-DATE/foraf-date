package org.foraf.appt.infrastructure.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.foraf.appt.application.port.AppointmentChanged;
import org.springframework.context.ApplicationEventPublisher;
import org.foraf.appt.application.command.ScheduleChangeHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** Schedule changes published by Medical Professionals. */
@Component
public class ScheduleEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(ScheduleEventConsumer.class);

    private final ScheduleChangeHandler changes;
    private final ObjectMapper json;
    private final ApplicationEventPublisher screens;

    public ScheduleEventConsumer(ScheduleChangeHandler changes, ObjectMapper json, ApplicationEventPublisher screens) {
        this.changes = changes;
        this.json = json;
        this.screens = screens;
    }

    record ScheduleEvent(UUID eventId, String type, UUID specialistId, Instant startAt, Instant endAt, Set<Integer> days,
                         List<ScheduleChangeHandler.Window> windows, Set<UUID> serviceIds, UUID serviceId, LocalTime closing) {
    }

    /** A message that cannot be read is dropped; any other failure is retried until it can be applied. */
    @KafkaListener(topics = "medp.schedule.events", groupId = "ms-appointments")
    public void receive(String message) {
        ScheduleEvent event;
        try {
            event = json.readerFor(ScheduleEvent.class)
                    .without(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .readValue(message);
        } catch (JsonProcessingException unreadable) {
            log.error("A schedule event could not be read", unreadable);
            return;
        }
        boolean aboutService = "ServiceDeactivated".equals(event.type()) && event.serviceId() != null;
        boolean aboutClinic = "ClinicHoursChanged".equals(event.type()) && event.closing() != null;
        if (event.eventId() == null || (event.specialistId() == null && !aboutService && !aboutClinic)) {
            log.error("A schedule event is incomplete: {}", event.type());
        } else if (aboutClinic) {
            changes.clinicHoursChanged(event.eventId(), event.closing());
        } else if (aboutService) {
            changes.serviceDeactivated(event.eventId(), event.serviceId());
        } else if ("HoursChanged".equals(event.type()) && event.windows() != null) {
            changes.hoursChanged(event.eventId(), event.specialistId(), event.windows());
        } else if ("ServicesChanged".equals(event.type()) && event.serviceIds() != null) {
            changes.servicesChanged(event.eventId(), event.specialistId(), event.serviceIds());
        } else if ("SpecialistDeactivated".equals(event.type())) {
            changes.specialistDeactivated(event.eventId(), event.specialistId());
        } else if ("ScheduleBlocked".equals(event.type()) && event.startAt() != null && event.endAt() != null) {
            changes.scheduleBlocked(event.eventId(), event.specialistId(), event.startAt(), event.endAt());
        } else if ("DaysDeactivated".equals(event.type()) && event.days() != null) {
            changes.daysDeactivated(event.eventId(), event.specialistId(), event.days());
        }
        // The free times changed even if no appointment was affected.
        screens.publishEvent(new AppointmentChanged());
    }
}
