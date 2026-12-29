package org.foraf.pay.adapter.in.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.UUID;
import org.foraf.pay.application.command.RefundHandler;
import org.foraf.pay.domain.RefundCause;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** Refunds or keeps the money of an appointment according to what happened to it. */
@Component
class AppointmentEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(AppointmentEventConsumer.class);

    private final RefundHandler refunds;
    private final ObjectMapper json;

    AppointmentEventConsumer(RefundHandler refunds, ObjectMapper json) {
        this.refunds = refunds;
        this.json = json;
    }

    record AppointmentEvent(String type, UUID appointmentId, Instant occurredAt, Instant startAt, String cause) {
    }

    /** A message that cannot be read is dropped; any other failure is retried until it can be applied. */
    @KafkaListener(topics = "appointments.events")
    void receive(String message) {
        AppointmentEvent event;
        try {
            event = json.readerFor(AppointmentEvent.class)
                    .without(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .readValue(message);
        } catch (JsonProcessingException unreadable) {
            log.error("An appointment event could not be read", unreadable);
            return;
        }
        if (event.type() == null || event.appointmentId() == null) {
            log.error("An appointment event is incomplete");
            return;
        }
        switch (event.type()) {
            case "AppointmentCancelled" -> refunds.refundAppointment(event.appointmentId(), cause(event.cause()));
            case "AppointmentPaymentNotApplied" ->
                    refunds.refundAppointment(event.appointmentId(), RefundCause.SYSTEM_FAILURE);
            case "AppointmentNoShow" -> refunds.noShow(event.appointmentId(),
                    event.startAt() == null ? event.occurredAt() : event.startAt());
            default -> {
            }
        }
    }

    /** Events published before they told their cause count as the clinic's. */
    private static RefundCause cause(String told) {
        if ("PATIENT".equals(told)) {
            return RefundCause.PATIENT;
        }
        return "NOT_RESCHEDULED".equals(told) ? RefundCause.NOT_RESCHEDULED : RefundCause.CLINIC;
    }
}
