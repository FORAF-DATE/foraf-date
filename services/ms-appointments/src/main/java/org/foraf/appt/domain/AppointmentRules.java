package org.foraf.appt.domain;

import java.time.Duration;
import java.time.Instant;

/** The rule values an administrator can change, and what they allow at a given moment. */
public record AppointmentRules(Duration hold, Duration minimumNotice, Duration bookingHorizon,
                               Duration changeDeadline, int maximumReschedules, Duration checkInOpens,
                               Duration checkInCloses) {

    /** Staff can book any slot that has not started; patients also need the minimum notice. */
    public void requireBookable(TimeSlot slot, ActorType actor, Instant now) {
        if (!slot.start().isAfter(now)) {
            throw new RuleViolationException(RuleViolationException.Code.TOO_SOON, "The slot has already started");
        }
        if (actor == ActorType.PATIENT && slot.start().isBefore(now.plus(minimumNotice))) {
            throw new RuleViolationException(RuleViolationException.Code.TOO_SOON,
                    "The slot does not give the minimum notice");
        }
        if (slot.start().isAfter(now.plus(bookingHorizon))) {
            throw new RuleViolationException(RuleViolationException.Code.BEYOND_HORIZON,
                    "The slot is beyond the booking horizon");
        }
    }

    /** Past the deadline only an administrator can change an appointment, and has to say why. */
    public void requireChangeable(Instant start, ActorType actor, String reason, Instant now) {
        if (!deadlinePassed(start, now)) {
            return;
        }
        if (actor != ActorType.ADMINISTRATOR || reason == null || reason.isBlank()) {
            throw new RuleViolationException(RuleViolationException.Code.DEADLINE_PASSED,
                    "The deadline to change this appointment has passed");
        }
    }

    public boolean deadlinePassed(Instant start, Instant now) {
        return now.isAfter(start.minus(changeDeadline));
    }

    public boolean checkInIsOpen(Instant start, Instant now) {
        return !now.isBefore(start.minus(checkInOpens)) && !now.isAfter(start.plus(checkInCloses));
    }

    public boolean isNoShow(Instant start, Instant now) {
        return now.isAfter(start.plus(checkInCloses));
    }
}
