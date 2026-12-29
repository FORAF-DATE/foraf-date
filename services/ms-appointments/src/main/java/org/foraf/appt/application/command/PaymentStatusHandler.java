package org.foraf.appt.application.command;

import java.util.UUID;
import org.foraf.appt.application.port.AppointmentRepository;
import org.foraf.appt.domain.PaymentStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Records what MS-Payments tells about the payment of an appointment. */
@Service
public class PaymentStatusHandler {

    private final AppointmentRepository appointments;

    public PaymentStatusHandler(AppointmentRepository appointments) {
        this.appointments = appointments;
    }

    @Transactional
    public void statusChanged(UUID eventId, UUID appointmentId, PaymentStatus status) {
        if (appointments.registerEvent(eventId)) {
            appointments.updatePaymentStatus(appointmentId, status);
        }
    }
}
