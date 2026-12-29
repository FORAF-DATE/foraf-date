package org.foraf.appt.application.command;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.foraf.appt.application.port.AppointmentEvent;
import org.foraf.appt.application.port.AppointmentRepository;
import org.foraf.appt.domain.Appointment;
import org.foraf.appt.domain.AppointmentStatus;
import org.foraf.appt.domain.PaymentStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Records what MS-Payments tells about the payment of an appointment. */
@Service
public class PaymentStatusHandler {

    private final AppointmentRepository appointments;
    private final Clock clock;

    public PaymentStatusHandler(AppointmentRepository appointments, Clock clock) {
        this.appointments = appointments;
        this.clock = clock;
    }

    @Transactional
    public void statusChanged(UUID eventId, UUID appointmentId, PaymentStatus status) {
        if (!appointments.registerEvent(eventId)) {
            return;
        }
        appointments.updatePaymentStatus(appointmentId, shown(appointmentId, status));
        if (status == PaymentStatus.PAID) {
            appointments.findById(appointmentId).ifPresent(this::confirmPaid);
        }
    }

    /** While the slot is held, an attempt in progress or given up leaves the payment pending. */
    private PaymentStatus shown(UUID appointmentId, PaymentStatus told) {
        boolean stillHeld = told == PaymentStatus.CANCELLED && appointments.findById(appointmentId)
                .filter(found -> found.status() == AppointmentStatus.HELD)
                .isPresent();
        return told == PaymentStatus.PROCESSING || stillHeld ? PaymentStatus.PENDING : told;
    }

    /** The payment confirms the held appointment; one whose slot was released cannot take the money. */
    private void confirmPaid(Appointment appointment) {
        Instant now = clock.instant();
        if (appointment.status() == AppointmentStatus.HELD && now.isBefore(appointment.holdExpiresAt())) {
            appointments.update(appointment, appointment.confirm(now), null, null);
        } else if (appointment.status() == AppointmentStatus.HELD
                || appointment.status() == AppointmentStatus.EXPIRED
                || appointment.status() == AppointmentStatus.CANCELLED) {
            appointments.publish(AppointmentEvent.paymentNotApplied(appointment));
        }
    }
}
