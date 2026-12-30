package org.foraf.appt.application.command;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.foraf.appt.application.port.AppointmentRepository;
import org.foraf.appt.application.port.ServiceCatalog;
import org.foraf.appt.application.query.AppointmentQueryHandler;
import org.foraf.appt.application.query.AvailabilityQueryHandler;
import org.foraf.appt.domain.ActorType;
import org.foraf.appt.domain.Appointment;
import org.foraf.appt.domain.AppointmentStatus;
import org.foraf.appt.domain.PaymentStatus;
import org.foraf.appt.domain.RuleViolationException;
import org.foraf.appt.domain.TimeSlot;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** Confirms, cancels and moves appointments. */
@Service
public class AppointmentCommandHandler {

    private final AppointmentRepository appointments;
    private final AppointmentQueryHandler queries;
    private final AvailabilityQueryHandler availability;
    private final Clock clock;
    private final ServiceCatalog catalog;
    private final boolean required;

    public AppointmentCommandHandler(AppointmentRepository appointments, AppointmentQueryHandler queries,
                                     AvailabilityQueryHandler availability, Clock clock, ServiceCatalog catalog,
                                     @Value("${appt.payment.required}") boolean required) {
        this.catalog = catalog;
        this.required = required;
        this.appointments = appointments;
        this.queries = queries;
        this.availability = availability;
        this.clock = clock;
    }

    public Appointment confirm(UUID appointmentId, UUID callerId, ActorType actor) {
        Appointment before = queries.require(appointmentId, callerId, actor);
        // Confirming again, after a lost answer, gives the same appointment.
        if (before.status() == AppointmentStatus.CONFIRMED) {
            return before;
        }
        if (required && appointments.findPaymentStatus(appointmentId).orElseThrow() != PaymentStatus.PAID
                && catalog.standardPrice().signum() > 0) {
            throw new RuleViolationException(RuleViolationException.Code.PAYMENT_REQUIRED,
                    "The appointment is confirmed when it is paid");
        }
        Appointment after = before.confirm(clock.instant());
        appointments.update(before, after, callerId, null);
        return after;
    }

    /** Whether a new booking has to be paid to be confirmed. */
    public boolean paymentRequired() {
        if (!required) {
            return false;
        }
        try {
            return catalog.standardPrice().signum() > 0;
        } catch (RuntimeException unknownPrice) {
            // Without the price, the client goes to pay, where the failure is handled.
            return true;
        }
    }

    public Appointment cancel(UUID appointmentId, String reason, UUID callerId, ActorType actor) {
        Appointment before = queries.require(appointmentId, callerId, actor);
        Appointment after = before.cancel(actor, reason, appointments.rules(), clock.instant());
        appointments.update(before, after, callerId, reason);
        return after;
    }

    /** @param specialistId null to stay with the same specialist */
    public Appointment reschedule(UUID appointmentId, UUID specialistId, Instant startAt, String reason,
                                  UUID callerId, ActorType actor) {
        Appointment before = queries.require(appointmentId, callerId, actor);
        UUID target = specialistId == null ? before.specialistId() : specialistId;
        before.requireReschedulable(actor, reason, appointments.rules(), clock.instant());
        TimeSlot slot = availability.offeredSlot(target, before.serviceId(), startAt);
        Appointment after = before.reschedule(target, slot, actor, reason, appointments.rules(), clock.instant());
        appointments.update(before, after, callerId, reason);
        return after;
    }
}
