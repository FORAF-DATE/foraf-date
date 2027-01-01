package org.foraf.cord.adapter.messaging;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.foraf.cord.usecase.TrackPatientChoice;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
class AppointmentEventsListener {

    private static final Logger log = LoggerFactory.getLogger(AppointmentEventsListener.class);
    private static final Set<String> CHOSEN = Set.of("AppointmentConfirmed", "AppointmentRescheduled");
    private static final Set<String> GIVEN_UP = Set.of("AppointmentCancelled", "AppointmentNoShow");

    private final TrackPatientChoice choices;
    private final ObjectMapper objectMapper;

    AppointmentEventsListener(TrackPatientChoice choices, ObjectMapper objectMapper) {
        this.choices = choices;
        this.objectMapper = objectMapper;
    }

    record AppointmentEvent(String type, Instant occurredAt, UUID appointmentId, UUID patientId, UUID specialistId,
                            Instant startAt) {
    }

    @KafkaListener(topics = "appointments.events", groupId = "ms-clinical-orders")
    void receive(String message) {
        AppointmentEvent event;
        try {
            event = objectMapper.readerFor(AppointmentEvent.class)
                    .without(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .readValue(message);
        } catch (JsonProcessingException unreadable) {
            log.error("An appointment event could not be read", unreadable);
            return;
        }
        boolean chosen = CHOSEN.contains(event.type());
        if (!chosen && !GIVEN_UP.contains(event.type())) {
            return;
        }
        if (event.appointmentId() == null || event.patientId() == null || event.specialistId() == null
                || event.startAt() == null || event.occurredAt() == null) {
            log.error("An appointment event is incomplete");
            return;
        }
        choices.on(event.appointmentId(), event.patientId(), event.specialistId(), event.startAt(), chosen,
                event.occurredAt());
    }
}
