package org.foraf.appt.application.command;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.foraf.appt.application.port.AppointmentRepository;
import org.foraf.appt.application.port.PatientDirectory;
import org.foraf.appt.application.port.SlotUnavailableException;
import org.foraf.appt.application.query.AppointmentQueryHandler;
import org.foraf.appt.application.query.AvailabilityQueryHandler;
import org.foraf.appt.domain.ActorType;
import org.foraf.appt.domain.Appointment;
import org.foraf.appt.domain.AppointmentStatus;
import org.foraf.appt.domain.RuleViolationException;
import org.foraf.appt.domain.TimeSlot;
import org.springframework.stereotype.Service;

/** Takes a slot for a few minutes, and releases it. */
@Service
public class HoldCommandHandler {

    private final AppointmentRepository appointments;
    private final AvailabilityQueryHandler availability;
    private final AppointmentQueryHandler queries;
    private final PatientDirectory patients;
    private final Clock clock;

    public HoldCommandHandler(AppointmentRepository appointments, AvailabilityQueryHandler availability,
                              AppointmentQueryHandler queries, PatientDirectory patients, Clock clock) {
        this.appointments = appointments;
        this.availability = availability;
        this.queries = queries;
        this.patients = patients;
        this.clock = clock;
    }

    public record Request(UUID patientId, UUID specialistId, UUID serviceId, Instant startAt) {
    }

    /** @param created false when the key had already been used for this same request */
    public record Result(Appointment appointment, boolean created) {
    }

    public Result hold(Request request, UUID callerId, ActorType actor, String idempotencyKey) {
        Optional<Appointment> previous = appointments.findByIdempotencyKey(callerId, idempotencyKey);
        if (previous.isPresent()) {
            return new Result(sameRequest(previous.get(), request), false);
        }
        if (!patients.hasProfile(request.patientId())) {
            throw new RuleViolationException(RuleViolationException.Code.NO_PATIENT_PROFILE, "The patient has no profile");
        }
        TimeSlot slot = availability.offeredSlot(request.specialistId(), request.serviceId(), request.startAt());
        Instant now = clock.instant();
        Appointment hold = Appointment.hold(request.patientId(), request.specialistId(), request.serviceId(), slot,
                actor, appointments.rules(), now);
        appointments.insertHold(hold, callerId, idempotencyKey, now);
        return new Result(hold, true);
    }

    public void release(UUID appointmentId, UUID callerId, ActorType actor) {
        Appointment before = queries.require(appointmentId, callerId, actor);
        if (before.status() != AppointmentStatus.HELD) {
            throw new SlotUnavailableException(SlotUnavailableException.Code.APPOINTMENT_CHANGED,
                    "The appointment is not on hold");
        }
        appointments.update(before, before.cancel(actor, null, appointments.rules(), clock.instant()), callerId,
                null);
    }

    /** The patient gave the payment up: the slot is free for someone else at once. Asking twice does no harm. */
    public void releaseUnpaid(UUID appointmentId) {
        appointments.findById(appointmentId)
                .filter(found -> found.status() == AppointmentStatus.HELD)
                .ifPresent(held -> release(appointmentId, held.patientId(), ActorType.PATIENT));
    }

    private static Appointment sameRequest(Appointment previous, Request request) {
        if (!previous.patientId().equals(request.patientId())
                || !previous.specialistId().equals(request.specialistId())
                || !previous.serviceId().equals(request.serviceId())
                || !previous.slot().start().equals(request.startAt())) {
            throw new RuleViolationException("The Idempotency-Key was already used for another request");
        }
        return previous;
    }
}
