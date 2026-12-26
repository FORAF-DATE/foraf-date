package org.foraf.appt.application.command;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.foraf.appt.application.port.AppointmentRepository;
import org.foraf.appt.application.port.NotFoundException;
import org.foraf.appt.application.port.PatientDirectory;
import org.foraf.appt.application.port.SlotProvider;
import org.foraf.appt.application.port.SlotUnavailableException;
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
    private final SlotProvider slots;
    private final PatientDirectory patients;
    private final Clock clock;

    public HoldCommandHandler(AppointmentRepository appointments, AvailabilityQueryHandler availability,
                              SlotProvider slots, PatientDirectory patients, Clock clock) {
        this.appointments = appointments;
        this.availability = availability;
        this.slots = slots;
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
            throw new RuleViolationException("The patient has no profile");
        }
        availability.requireCompatible(request.specialistId(), request.serviceId());
        LocalDate day = LocalDate.ofInstant(request.startAt(), clock.getZone());
        TimeSlot slot = slots.workingSlots(request.specialistId(), request.serviceId(), day, day).stream()
                .filter(working -> working.start().equals(request.startAt()))
                .findFirst()
                .orElseThrow(() -> new SlotUnavailableException("The specialist does not offer this time"));
        Instant now = clock.instant();
        Appointment hold = Appointment.hold(request.patientId(), request.specialistId(), request.serviceId(), slot,
                actor, appointments.rules(), now);
        appointments.insertHold(hold, callerId, idempotencyKey, now);
        return new Result(hold, true);
    }

    /** A patient can only release their own hold; another one is reported as missing. */
    public void release(UUID appointmentId, UUID callerId, ActorType actor) {
        Appointment appointment = appointments.findById(appointmentId)
                .filter(found -> actor != ActorType.PATIENT || found.patientId().equals(callerId))
                .orElseThrow(() -> new NotFoundException("The hold does not exist"));
        if (appointment.status() != AppointmentStatus.HELD) {
            throw new SlotUnavailableException("The appointment is not on hold");
        }
        appointments.updateStatus(appointment.cancel(actor, null, appointments.rules(), clock.instant()),
                appointment.status(), callerId);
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
