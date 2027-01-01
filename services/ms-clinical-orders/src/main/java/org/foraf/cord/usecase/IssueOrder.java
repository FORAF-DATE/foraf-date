package org.foraf.cord.usecase;

import java.security.SecureRandom;
import java.time.Clock;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import org.foraf.cord.domain.ClinicalOrder;
import org.foraf.cord.domain.ConflictException;
import org.foraf.cord.domain.ExamCode;
import org.foraf.cord.domain.ForbiddenException;
import org.foraf.cord.domain.OrderType;
import org.foraf.cord.usecase.port.Appointments;
import org.foraf.cord.usecase.port.OrderEvents;
import org.foraf.cord.usecase.port.OrderRepository;
import org.foraf.cord.usecase.port.Patients;
import org.foraf.cord.usecase.port.Specialists;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public class IssueOrder {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final OrderRepository orders;
    private final Appointments appointments;
    private final Specialists specialists;
    private final Patients patients;
    private final OrderEvents events;
    private final TransactionTemplate transaction;
    private final Clock clock;

    public IssueOrder(OrderRepository orders, Appointments appointments, Specialists specialists, Patients patients,
                      OrderEvents events, TransactionTemplate transaction, Clock clock) {
        this.orders = orders;
        this.appointments = appointments;
        this.specialists = specialists;
        this.patients = patients;
        this.events = events;
        this.transaction = transaction;
        this.clock = clock;
    }

    /** Asking again with the same key returns the order already issued. */
    public ClinicalOrder issue(UUID appointmentId, OrderType type, ExamCode examCode, String description,
                               String idempotencyKey, Caller doctor) {
        UUID specialist = specialists.own(doctor.token());
        Optional<ClinicalOrder> repeated = orders.findByIssueKey(specialist, idempotencyKey);
        if (repeated.isPresent()) {
            return repeated.get();
        }
        Appointments.Appointment appointment = appointments.find(appointmentId);
        if (!appointment.specialistId().equals(specialist)) {
            throw new ForbiddenException("The appointment is of another ophthalmologist");
        }
        if (!"IN_CONSULTATION".equals(appointment.status())) {
            throw new ConflictException("Orders are issued during the consultation");
        }
        byte[] code = new byte[16];
        RANDOM.nextBytes(code);
        ClinicalOrder order = ClinicalOrder.issue(appointmentId, appointment.patientId(),
                patients.name(appointment.patientId()), specialist, appointment.specialistName(), type, examCode,
                description, HexFormat.of().formatHex(code), idempotencyKey, clock.instant());
        try {
            transaction.executeWithoutResult(status -> {
                orders.insert(order);
                events.add(OrderEvents.ISSUED, order);
            });
        } catch (DuplicateKeyException sentTwice) {
            return orders.findByIssueKey(specialist, idempotencyKey).orElseThrow(() -> sentTwice);
        }
        return order;
    }
}
