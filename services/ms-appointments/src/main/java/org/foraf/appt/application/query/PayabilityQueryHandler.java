package org.foraf.appt.application.query;

import java.util.UUID;
import org.foraf.appt.application.port.AppointmentRepository;
import org.foraf.appt.application.port.NotFoundException;
import org.foraf.appt.domain.Appointment;
import org.foraf.appt.domain.AppointmentStatus;
import org.foraf.appt.domain.PaymentStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Tells whether an appointment can be paid: only a confirmed one that has not been paid. */
@Service
public class PayabilityQueryHandler {

    public record Payability(UUID appointmentId, UUID patientId, String status, String paymentStatus,
                             boolean payable) {
    }

    private final AppointmentRepository appointments;

    public PayabilityQueryHandler(AppointmentRepository appointments) {
        this.appointments = appointments;
    }

    @Transactional(readOnly = true)
    public Payability of(UUID appointmentId) {
        Appointment appointment = appointments.findById(appointmentId)
                .orElseThrow(() -> new NotFoundException("The appointment does not exist"));
        PaymentStatus payment = appointments.findPaymentStatus(appointmentId).orElseThrow();
        boolean payable = appointment.status() == AppointmentStatus.CONFIRMED && payment == PaymentStatus.PENDING;
        return new Payability(appointment.id(), appointment.patientId(), appointment.status().name(),
                payment.name(), payable);
    }
}
