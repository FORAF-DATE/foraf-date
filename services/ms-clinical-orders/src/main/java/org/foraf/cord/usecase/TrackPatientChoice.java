package org.foraf.cord.usecase;

import java.time.Instant;
import java.util.UUID;
import org.foraf.cord.domain.OrderStatus;
import org.foraf.cord.usecase.port.OrderEvents;
import org.foraf.cord.usecase.port.OrderRepository;
import org.foraf.cord.usecase.port.PatientChoices;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Follows whom the patient chooses, and tells that ophthalmologist about results waiting for review. */
@Component
public class TrackPatientChoice {

    private final PatientChoices choices;
    private final OrderRepository orders;
    private final OrderEvents events;

    public TrackPatientChoice(PatientChoices choices, OrderRepository orders, OrderEvents events) {
        this.choices = choices;
        this.orders = orders;
        this.events = events;
    }

    @Transactional
    public void on(UUID appointmentId, UUID patientId, UUID specialistId, Instant startAt, boolean active,
                   Instant occurredAt) {
        if (choices.record(appointmentId, patientId, specialistId, startAt, active, occurredAt) && active) {
            orders.ofPatient(patientId).stream()
                    .filter(order -> order.status() == OrderStatus.UPLOADED
                            && !order.specialistId().equals(specialistId))
                    .forEach(order -> events.addFor(OrderEvents.RESULT_PENDING, order, specialistId));
        }
    }
}
