package org.foraf.appt.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * An appointment and the changes it accepts. It is immutable: every change returns the new state, after checking the
 * status lifecycle and the rules.
 *
 * @param needsReschedule the clinic can no longer attend it at this time, so moving or cancelling it has no
 *                        deadline, moving it does not count as a reschedule, and it is never a no-show: if nobody moves it, it is
 *                        cancelled
 */
public record Appointment(UUID id, UUID patientId, UUID specialistId, UUID serviceId, TimeSlot slot,
                          AppointmentStatus status, Instant holdExpiresAt, UUID checkInToken, Instant checkedInAt,
                          boolean needsReschedule, int rescheduleCount) {

    public static Appointment hold(UUID patientId, UUID specialistId, UUID serviceId, TimeSlot slot, ActorType actor,
                                   AppointmentRules rules, Instant now) {
        rules.requireBookable(slot, actor, now);
        return new Appointment(UUID.randomUUID(), patientId, specialistId, serviceId, slot, AppointmentStatus.HELD,
                now.plus(rules.hold()), null, null, false, 0);
    }

    public Appointment confirm(Instant now) {
        requireTransition(AppointmentStatus.CONFIRMED);
        if (!now.isBefore(holdExpiresAt)) {
            throw new RuleViolationException(RuleViolationException.Code.HOLD_EXPIRED, "The temporary hold has expired");
        }
        return with(AppointmentStatus.CONFIRMED, null, UUID.randomUUID(), null);
    }

    /**
     * Keeps the slot longer while it is being paid: never shorter than it was, never past the time of the
     * appointment and never longer than {@code limit} in total for one hold.
     */
    public Instant extendedHold(Duration extension, Instant latest, Instant now) {
        if (status != AppointmentStatus.HELD || !now.isBefore(holdExpiresAt)) {
            throw new RuleViolationException(RuleViolationException.Code.HOLD_EXPIRED, "The temporary hold has expired");
        }
        Instant wanted = now.plus(extension);
        for (Instant bound : new Instant[] {latest, slot.start()}) {
            if (wanted.isAfter(bound)) {
                wanted = bound;
            }
        }
        return wanted.isAfter(holdExpiresAt) ? wanted : holdExpiresAt;
    }

    public Appointment expire(Instant now) {
        requireTransition(AppointmentStatus.EXPIRED);
        if (now.isBefore(holdExpiresAt)) {
            throw new RuleViolationException("The temporary hold is still active");
        }
        return with(AppointmentStatus.EXPIRED, null, checkInToken, checkedInAt);
    }

    /** Releasing a hold has no deadline, nor does cancelling an appointment the clinic has to move. */
    public Appointment cancel(ActorType actor, String reason, AppointmentRules rules, Instant now) {
        requireTransition(AppointmentStatus.CANCELLED);
        if (status == AppointmentStatus.CONFIRMED && !needsReschedule) {
            rules.requireChangeable(slot.start(), actor, reason, now);
        }
        return with(AppointmentStatus.CANCELLED, null, checkInToken, checkedInAt);
    }

    /** Moves a confirmed appointment, or one the clinic did not attend, possibly to another specialist. */
    public Appointment reschedule(UUID newSpecialistId, TimeSlot newSlot, ActorType actor, String reason,
                                  AppointmentRules rules, Instant now) {
        requireReschedulable(actor, reason, rules, now);
        // Only the changes the patient makes use up the ones allowed.
        int count = movedForTheClinic() || actor != ActorType.PATIENT ? rescheduleCount : rescheduleCount + 1;
        rules.requireBookable(newSlot, actor, now);
        // A new code, so a copy of the previous one no longer checks in.
        return new Appointment(id, patientId, newSpecialistId, serviceId, newSlot, AppointmentStatus.CONFIRMED, null,
                UUID.randomUUID(), null, false, count);
    }

    /** Checked before the new time, so the answer names what really stops the change. */
    public void requireReschedulable(ActorType actor, String reason, AppointmentRules rules, Instant now) {
        if (status != AppointmentStatus.CONFIRMED && status != AppointmentStatus.NOT_ATTENDED) {
            throw new InvalidTransitionException(status, AppointmentStatus.CONFIRMED);
        }
        if (movedForTheClinic()) {
            return;
        }
        rules.requireChangeable(slot.start(), actor, reason, now);
        if (reschedulesExhausted(rules)) {
            throw new RuleViolationException(RuleViolationException.Code.MAX_RESCHEDULES,
                    "The appointment cannot be rescheduled again");
        }
    }

    public boolean reschedulesExhausted(AppointmentRules rules) {
        return !movedForTheClinic() && rescheduleCount >= rules.maximumReschedules();
    }

    /** Moving it has no deadline and costs the patient nothing: the clinic is why it has to move. */
    public boolean movedForTheClinic() {
        return needsReschedule || status == AppointmentStatus.NOT_ATTENDED;
    }

    public Appointment requireReschedule() {
        if (status != AppointmentStatus.CONFIRMED) {
            throw new InvalidTransitionException(status, AppointmentStatus.CONFIRMED);
        }
        return new Appointment(id, patientId, specialistId, serviceId, slot, status, holdExpiresAt, checkInToken,
                checkedInAt, true, rescheduleCount);
    }

    public Appointment checkIn(AppointmentRules rules, Instant now) {
        if (status != AppointmentStatus.CONFIRMED) {
            throw new InvalidTransitionException(status, AppointmentStatus.CHECKED_IN);
        }
        if (needsReschedule) {
            throw new RuleViolationException("The appointment has to be rescheduled before check-in");
        }
        if (!rules.checkInIsOpen(slot.start(), now)) {
            throw new RuleViolationException("Check-in is not open for this appointment");
        }
        return with(AppointmentStatus.CHECKED_IN, null, checkInToken, now);
    }

    /** An appointment the clinic has to move is never the patient's absence. */
    public Appointment markNoShow(AppointmentRules rules, Instant now) {
        requireTransition(AppointmentStatus.NO_SHOW);
        if (needsReschedule || !rules.isNoShow(slot.start(), now)) {
            throw new RuleViolationException("The appointment is not a no-show");
        }
        return with(AppointmentStatus.NO_SHOW, null, checkInToken, null);
    }

    /** Arrived and went away before being seen: the absence is the patient's. */
    public Appointment leave() {
        if (status != AppointmentStatus.CHECKED_IN) {
            throw new InvalidTransitionException(status, AppointmentStatus.NO_SHOW);
        }
        return with(AppointmentStatus.NO_SHOW, null, checkInToken, checkedInAt);
    }

    /** Nobody moved it in time: it is cancelled on the clinic's account, at the moment it would be a no-show. */
    public Appointment cancelUnmoved(AppointmentRules rules, Instant now) {
        requireTransition(AppointmentStatus.CANCELLED);
        if (!needsReschedule || !rules.isNoShow(slot.start(), now)) {
            throw new RuleViolationException("The appointment can still be rescheduled");
        }
        return with(AppointmentStatus.CANCELLED, null, checkInToken, null);
    }

    public Appointment markNotAttended(String reason) {
        requireTransition(AppointmentStatus.NOT_ATTENDED);
        requireReason(reason);
        return with(AppointmentStatus.NOT_ATTENDED, null, checkInToken, checkedInAt);
    }

    public Appointment startConsultation() {
        requireTransition(AppointmentStatus.IN_CONSULTATION);
        return with(AppointmentStatus.IN_CONSULTATION, null, checkInToken, checkedInAt);
    }

    public Appointment completeConsultation() {
        requireTransition(AppointmentStatus.COMPLETED);
        return with(AppointmentStatus.COMPLETED, null, checkInToken, checkedInAt);
    }

    private void requireTransition(AppointmentStatus next) {
        if (!status.canBecome(next)) {
            throw new InvalidTransitionException(status, next);
        }
    }

    private static void requireReason(String reason) {
        if (reason == null || reason.isBlank()) {
            throw new RuleViolationException("A reason is required");
        }
    }

    private Appointment with(AppointmentStatus next, Instant expiresAt, UUID token, Instant arrivedAt) {
        return new Appointment(id, patientId, specialistId, serviceId, slot, next, expiresAt, token, arrivedAt,
                needsReschedule, rescheduleCount);
    }
}
