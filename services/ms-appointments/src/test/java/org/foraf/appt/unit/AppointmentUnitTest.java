package org.foraf.appt.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.foraf.appt.domain.ActorType;
import org.foraf.appt.domain.Appointment;
import org.foraf.appt.domain.AppointmentRules;
import org.foraf.appt.domain.AppointmentStatus;
import org.foraf.appt.domain.InvalidTransitionException;
import org.foraf.appt.domain.RuleViolationException;
import org.foraf.appt.domain.TimeSlot;
import org.junit.jupiter.api.Test;

class AppointmentUnitTest {

    private static final Instant NOW = Instant.parse("2027-01-04T12:00:00Z");
    private static final Duration SECOND = Duration.ofSeconds(1);
    private static final Duration HOLD = Duration.ofMinutes(3);
    private static final Instant START = NOW.plus(Duration.ofDays(3));
    private static final Instant TOO_LATE_TO_CHANGE = START.minus(Duration.ofHours(1));
    private static final Instant ABSENT = START.plus(Duration.ofMinutes(16));

    private final AppointmentRules rules = new AppointmentRules(HOLD, Duration.ofHours(2), Duration.ofDays(30),
            Duration.ofHours(24), 2, Duration.ofMinutes(30), Duration.ofMinutes(15));

    private static TimeSlot slotAt(Instant start) {
        return new TimeSlot(start, start.plus(Duration.ofMinutes(30)));
    }

    private Appointment held() {
        return Appointment.hold(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), slotAt(START),
                ActorType.PATIENT, rules, NOW);
    }

    private Appointment confirmed() {
        return held().confirm(NOW);
    }

    private Appointment moved(Appointment appointment, int days) {
        return appointment.reschedule(appointment.specialistId(), slotAt(START.plus(Duration.ofDays(days))),
                ActorType.PATIENT, null, rules, NOW);
    }

    @Test
    void holdStartsWithItsExpiryAndNoCode() {
        Appointment appointment = held();
        assertEquals(AppointmentStatus.HELD, appointment.status());
        assertEquals(NOW.plus(HOLD), appointment.holdExpiresAt());
        assertNull(appointment.checkInToken());
    }

    @Test
    void holdFollowsTheBookingRules() {
        assertThrows(RuleViolationException.class, () -> Appointment.hold(UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), slotAt(NOW), ActorType.PATIENT, rules, NOW));
    }

    @Test
    void holdIsConfirmedOnlyWhileActive() {
        Appointment held = held();
        Appointment confirmed = held.confirm(NOW.plus(HOLD).minus(SECOND));
        assertEquals(AppointmentStatus.CONFIRMED, confirmed.status());
        assertNull(confirmed.holdExpiresAt());
        assertNotNull(confirmed.checkInToken());
        assertThrows(RuleViolationException.class, () -> held.confirm(NOW.plus(HOLD)));
    }

    @Test
    void holdExpiresOnlyWhenItsTimeIsOver() {
        Appointment held = held();
        assertThrows(RuleViolationException.class, () -> held.expire(NOW.plus(HOLD).minus(SECOND)));
        assertEquals(AppointmentStatus.EXPIRED, held.expire(NOW.plus(HOLD)).status());
    }

    @Test
    void cancellationRespectsTheDeadline() {
        Appointment confirmed = confirmed();
        assertEquals(AppointmentStatus.CANCELLED,
                confirmed.cancel(ActorType.PATIENT, null, rules, NOW).status());
        assertThrows(RuleViolationException.class,
                () -> confirmed.cancel(ActorType.PATIENT, null, rules, TOO_LATE_TO_CHANGE));
    }

    @Test
    void releasingAHoldOrAFlaggedAppointmentHasNoDeadline() {
        assertEquals(AppointmentStatus.CANCELLED,
                held().cancel(ActorType.PATIENT, null, rules, TOO_LATE_TO_CHANGE).status());
        assertEquals(AppointmentStatus.CANCELLED, confirmed().requireReschedule()
                .cancel(ActorType.PATIENT, null, rules, TOO_LATE_TO_CHANGE).status());
    }

    @Test
    void reschedulingIssuesANewCodeAndCounts() {
        Appointment confirmed = confirmed();
        Appointment moved = moved(confirmed, 1);
        assertEquals(1, moved.rescheduleCount());
        assertEquals(START.plus(Duration.ofDays(1)), moved.slot().start());
        assertNotEquals(confirmed.checkInToken(), moved.checkInToken());
    }

    @Test
    void reschedulesMadeByStaffDoNotCount() {
        Appointment confirmed = confirmed();

        Appointment moved = confirmed.reschedule(confirmed.specialistId(), slotAt(START.plus(Duration.ofDays(1))),
                ActorType.RECEPTIONIST, null, rules, START.minus(Duration.ofDays(3)));

        assertEquals(0, moved.rescheduleCount());
    }

    @Test
    void reschedulingStopsAtTheLimit() {
        Appointment twice = moved(moved(confirmed(), 1), 2);
        RuleViolationException error = assertThrows(RuleViolationException.class, () -> moved(twice, 3));
        assertEquals(RuleViolationException.Code.MAX_RESCHEDULES, error.code());
    }

    @Test
    void aFlaggedAppointmentIsMovedWithoutDeadlineLimitOrCount() {
        Appointment flagged = moved(moved(confirmed(), 1), 2).requireReschedule();
        Appointment moved = flagged.reschedule(flagged.specialistId(), slotAt(START.plus(Duration.ofDays(5))),
                ActorType.PATIENT, null, rules, flagged.slot().start().minus(Duration.ofHours(1)));
        assertEquals(2, moved.rescheduleCount());
        assertFalse(moved.needsReschedule());
    }

    @Test
    void onlyConfirmedAppointmentsAreRescheduledOrFlagged() {
        Appointment held = held();
        assertThrows(InvalidTransitionException.class, () -> moved(held, 1));
        assertThrows(InvalidTransitionException.class, held::requireReschedule);
    }

    @Test
    void checkInNeedsAnOpenWindowAndNoPendingReschedule() {
        Appointment confirmed = confirmed();
        Appointment arrived = confirmed.checkIn(rules, START);
        assertEquals(AppointmentStatus.CHECKED_IN, arrived.status());
        assertEquals(START, arrived.checkedInAt());
        assertThrows(RuleViolationException.class, () -> confirmed.checkIn(rules, NOW));
        assertThrows(RuleViolationException.class, () -> confirmed.requireReschedule().checkIn(rules, START));
        assertThrows(InvalidTransitionException.class, () -> held().checkIn(rules, START));
    }

    @Test
    void noShowNeedsTheWindowToBeClosed() {
        Appointment confirmed = confirmed();
        assertThrows(RuleViolationException.class, () -> confirmed.markNoShow(rules, START));
        assertEquals(AppointmentStatus.NO_SHOW, confirmed.markNoShow(rules, ABSENT).status());
    }

    @Test
    void anUnmovedFlaggedAppointmentIsCancelledInsteadOfNoShow() {
        Appointment flagged = confirmed().requireReschedule();
        assertThrows(RuleViolationException.class, () -> flagged.markNoShow(rules, ABSENT));
        assertThrows(RuleViolationException.class, () -> flagged.cancelUnmoved(rules, START));
        assertThrows(RuleViolationException.class, () -> confirmed().cancelUnmoved(rules, ABSENT));
        assertEquals(AppointmentStatus.CANCELLED, flagged.cancelUnmoved(rules, ABSENT).status());
    }

    @Test
    void aNoShowCannotBeRecovered() {
        Appointment absent = confirmed().markNoShow(rules, ABSENT);
        assertThrows(InvalidTransitionException.class, () -> absent.checkIn(rules, START));
        assertThrows(InvalidTransitionException.class,
                () -> absent.requireReschedulable(ActorType.ADMINISTRATOR, "Asked", rules, ABSENT));
    }

    @Test
    void consultationFollowsCheckIn() {
        Appointment arrived = confirmed().checkIn(rules, START);
        Appointment completed = arrived.startConsultation().completeConsultation();
        assertEquals(AppointmentStatus.COMPLETED, completed.status());
        assertEquals(START, completed.checkedInAt());
        assertThrows(InvalidTransitionException.class, () -> confirmed().startConsultation());
        assertThrows(InvalidTransitionException.class, arrived::completeConsultation);
    }

    @Test
    void leavingWithoutBeingAttendedNeedsAReason() {
        Appointment arrived = confirmed().checkIn(rules, START);
        assertThrows(RuleViolationException.class, () -> arrived.markNotAttended(null));
        assertEquals(AppointmentStatus.NOT_ATTENDED, arrived.markNotAttended("Left the clinic").status());
    }
}
