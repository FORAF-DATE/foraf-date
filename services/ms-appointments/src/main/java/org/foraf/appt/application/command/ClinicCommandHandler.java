package org.foraf.appt.application.command;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import java.util.function.UnaryOperator;
import org.foraf.appt.application.port.AppointmentRepository;
import org.foraf.appt.application.port.NotFoundException;
import org.foraf.appt.application.port.SlotUnavailableException;
import org.foraf.appt.application.port.SpecialistDirectory;
import org.foraf.appt.domain.Appointment;
import org.foraf.appt.domain.WaitingRoom;
import org.foraf.appt.domain.AppointmentRules;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** What happens to an appointment on its day: arrival, absence and consultation. */
@Service
public class ClinicCommandHandler {

    private static final Logger log = LoggerFactory.getLogger(ClinicCommandHandler.class);

    private final AppointmentRepository appointments;
    private final SpecialistDirectory specialists;
    private final Clock clock;

    public ClinicCommandHandler(AppointmentRepository appointments, SpecialistDirectory specialists, Clock clock) {
        this.appointments = appointments;
        this.specialists = specialists;
        this.clock = clock;
    }

    public Appointment checkIn(UUID appointmentId, UUID actorId) {
        return change(find(appointmentId), found -> found.checkIn(appointments.rules(), clock.instant()), actorId,
                null);
    }

    /** By the code of the patient's QR. */
    public Appointment checkInByToken(UUID token, UUID actorId) {
        Appointment before = appointments.findByCheckInToken(token)
                .orElseThrow(() -> new NotFoundException("The code does not belong to an appointment"));
        return change(before, found -> found.checkIn(appointments.rules(), clock.instant()), actorId, null);
    }

    public Appointment markNotAttended(UUID appointmentId, String reason, UUID actorId) {
        return change(find(appointmentId), found -> found.markNotAttended(reason), actorId, reason);
    }

    public Appointment markLeft(UUID appointmentId, UUID actorId) {
        return change(find(appointmentId), Appointment::leave, actorId, "The patient left before being attended");
    }

    public Appointment startConsultation(UUID appointmentId, UUID actorId, String bearerToken) {
        return change(ownOfSpecialist(appointmentId, bearerToken), Appointment::startConsultation, actorId, null);
    }

    public Appointment completeConsultation(UUID appointmentId, UUID actorId, String bearerToken) {
        return change(ownOfSpecialist(appointmentId, bearerToken), Appointment::completeConsultation, actorId, null);
    }

    /** Closes the appointments whose time passed: a no-show, or cancelled if the clinic had to move it. */
    public void closeMissed() {
        AppointmentRules rules = appointments.rules();
        Instant now = clock.instant();
        for (Appointment due : appointments.findAwaitingCheckIn(now.minus(rules.checkInCloses()))) {
            try {
                if (due.needsReschedule()) {
                    change(due, found -> found.cancelUnmoved(rules, now), null,
                            "Not rescheduled after a change in the clinic's schedule");
                } else {
                    change(due, found -> found.markNoShow(rules, now), null, null);
                }
            } catch (SlotUnavailableException changedMeanwhile) {
                log.debug("The appointment {} changed before it could be marked", due.id(), changedMeanwhile);
            }
        }
    }

    /** Whoever checked in and was never seen is not attended once the clinic has closed. */
    public void closeWaiting() {
        String reason = "The clinic closed before the patient was attended";
        for (Appointment waiting : appointments.findStillWaiting(WaitingRoom.closedBefore(clock, appointments.closingTime()))) {
            try {
                change(waiting, found -> found.markNotAttended(reason), null, reason);
            } catch (SlotUnavailableException changedMeanwhile) {
                log.debug("The appointment {} changed before it could be closed", waiting.id(), changedMeanwhile);
            }
        }
    }

    /** A consultation nobody finished is over once the clinic has closed. */
    public void closeConsultations() {
        for (Appointment open : appointments.findStillInConsultation(WaitingRoom.closedBefore(clock, appointments.closingTime()))) {
            try {
                change(open, Appointment::completeConsultation, null,
                        "Closed automatically when the clinic day ended");
            } catch (SlotUnavailableException changedMeanwhile) {
                log.debug("The consultation {} changed before it could be closed", open.id(), changedMeanwhile);
            }
        }
    }

    /** Another specialist's appointment is reported as missing. */
    private Appointment ownOfSpecialist(UUID appointmentId, String bearerToken) {
        UUID specialistId = specialists.ownSpecialistId(bearerToken);
        Appointment appointment = find(appointmentId);
        if (!appointment.specialistId().equals(specialistId)) {
            throw new NotFoundException("The appointment does not exist");
        }
        return appointment;
    }

    private Appointment find(UUID appointmentId) {
        return appointments.findById(appointmentId)
                .orElseThrow(() -> new NotFoundException("The appointment does not exist"));
    }

    private Appointment change(Appointment before, UnaryOperator<Appointment> rule, UUID actorId, String reason) {
        Appointment after = rule.apply(before);
        appointments.update(before, after, actorId, reason);
        return after;
    }
}
