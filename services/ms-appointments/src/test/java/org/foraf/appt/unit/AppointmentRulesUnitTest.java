package org.foraf.appt.unit;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import org.foraf.appt.domain.ActorType;
import org.foraf.appt.domain.AppointmentRules;
import org.foraf.appt.domain.RuleViolationException;
import org.foraf.appt.domain.TimeSlot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Each limit is checked on both sides of its boundary. */
class AppointmentRulesUnitTest {

    private static final Instant NOW = Instant.parse("2027-01-04T12:00:00Z");
    private static final Duration SECOND = Duration.ofSeconds(1);
    private static final Duration NOTICE = Duration.ofHours(2);
    private static final Duration HORIZON = Duration.ofDays(30);
    private static final Duration DEADLINE = Duration.ofHours(24);
    private static final Duration OPENS = Duration.ofMinutes(30);
    private static final Duration CLOSES = Duration.ofMinutes(15);

    private final AppointmentRules rules =
            new AppointmentRules(Duration.ofMinutes(3), NOTICE, HORIZON, DEADLINE, 2, OPENS, CLOSES);

    private static TimeSlot slotAt(Instant start) {
        return new TimeSlot(start, start.plus(Duration.ofMinutes(30)));
    }

    @ParameterizedTest
    @EnumSource(ActorType.class)
    void nobodyBooksASlotThatHasStarted(ActorType actor) {
        assertThrows(RuleViolationException.class, () -> rules.requireBookable(slotAt(NOW), actor, NOW));
    }

    @Test
    void patientNeedsTheMinimumNotice() {
        assertDoesNotThrow(() -> rules.requireBookable(slotAt(NOW.plus(NOTICE)), ActorType.PATIENT, NOW));
        assertThrows(RuleViolationException.class,
                () -> rules.requireBookable(slotAt(NOW.plus(NOTICE).minus(SECOND)), ActorType.PATIENT, NOW));
    }

    @ParameterizedTest
    @EnumSource(value = ActorType.class, names = {"RECEPTIONIST", "ADMINISTRATOR"})
    void staffDoesNotNeedTheMinimumNotice(ActorType actor) {
        assertDoesNotThrow(() -> rules.requireBookable(slotAt(NOW.plus(SECOND)), actor, NOW));
    }

    @ParameterizedTest
    @EnumSource(ActorType.class)
    void nobodyBooksBeyondTheHorizon(ActorType actor) {
        assertDoesNotThrow(() -> rules.requireBookable(slotAt(NOW.plus(HORIZON)), actor, NOW));
        assertThrows(RuleViolationException.class,
                () -> rules.requireBookable(slotAt(NOW.plus(HORIZON).plus(SECOND)), actor, NOW));
    }

    @Test
    void anyoneChangesUntilTheDeadline() {
        assertDoesNotThrow(() -> rules.requireChangeable(NOW.plus(DEADLINE), ActorType.PATIENT, null, NOW));
    }

    @ParameterizedTest
    @EnumSource(value = ActorType.class, names = {"PATIENT", "RECEPTIONIST"})
    void pastTheDeadlineAReasonIsNotEnoughForOthers(ActorType actor) {
        Instant start = NOW.plus(DEADLINE).minus(SECOND);
        RuleViolationException error = assertThrows(RuleViolationException.class,
                () -> rules.requireChangeable(start, actor, "Emergency", NOW));
        assertEquals(RuleViolationException.Code.DEADLINE_PASSED, error.code());
    }

    @Test
    void pastTheDeadlineAnAdministratorNeedsAReason() {
        Instant start = NOW.plus(DEADLINE).minus(SECOND);
        assertDoesNotThrow(() -> rules.requireChangeable(start, ActorType.ADMINISTRATOR, "Emergency", NOW));
        assertThrows(RuleViolationException.class,
                () -> rules.requireChangeable(start, ActorType.ADMINISTRATOR, null, NOW));
        assertThrows(RuleViolationException.class,
                () -> rules.requireChangeable(start, ActorType.ADMINISTRATOR, " ", NOW));
    }

    @Test
    void checkInIsOpenOnlyInsideItsWindow() {
        Instant start = NOW;
        assertTrue(rules.checkInIsOpen(start, start.minus(OPENS)));
        assertTrue(rules.checkInIsOpen(start, start.plus(CLOSES)));
        assertFalse(rules.checkInIsOpen(start, start.minus(OPENS).minus(SECOND)));
        assertFalse(rules.checkInIsOpen(start, start.plus(CLOSES).plus(SECOND)));
    }

    @Test
    void absenceStartsWhenCheckInCloses() {
        assertFalse(rules.isNoShow(NOW, NOW.plus(CLOSES)));
        assertTrue(rules.isNoShow(NOW, NOW.plus(CLOSES).plus(SECOND)));
    }

    @Test
    void slotMustStartBeforeItEnds() {
        assertThrows(IllegalArgumentException.class, () -> new TimeSlot(NOW, NOW));
        assertThrows(IllegalArgumentException.class, () -> new TimeSlot(NOW, NOW.minus(SECOND)));
    }
}
