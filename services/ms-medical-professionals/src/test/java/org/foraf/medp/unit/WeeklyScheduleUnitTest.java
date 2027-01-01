package org.foraf.medp.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import org.foraf.medp.domain.ClinicHours;
import org.foraf.medp.domain.InvalidScheduleException;
import org.foraf.medp.domain.OverlappingScheduleException;
import org.foraf.medp.domain.WeeklySchedule;
import org.foraf.medp.domain.WeeklySchedule.SlotDefinition;
import org.foraf.medp.domain.WeeklyScheduleSlot;
import org.junit.jupiter.api.Test;

class WeeklyScheduleUnitTest {

    private static final UUID SPECIALIST = UUID.randomUUID();

    private static SlotDefinition slot(int day, String start, String end) {
        return new SlotDefinition(day, LocalTime.parse(start), LocalTime.parse(end));
    }

    @Test
    void refusesWeekendsAndHoursOutsideTheClinic() {
        for (SlotDefinition outside : List.of(slot(6, "08:00", "12:00"), slot(7, "08:00", "12:00"),
                slot(1, "07:00", "12:00"), slot(1, "08:00", "15:30"))) {
            WeeklySchedule schedule = WeeklySchedule.of(SPECIALIST, List.of(outside));
            assertThrows(InvalidScheduleException.class, () -> schedule.requireWorkingHours(ClinicHours.DEFAULT));
        }
    }

    @Test
    void newClinicHoursMoveFullDaysAndCutTheRest() {
        WeeklySchedule schedule = WeeklySchedule.of(SPECIALIST, List.of(slot(1, "08:00", "15:00"),
                slot(2, "09:00", "12:00"), slot(3, "14:00", "14:30")));

        WeeklySchedule moved = schedule.movedTo(ClinicHours.DEFAULT,
                new ClinicHours(LocalTime.parse("10:00"), LocalTime.parse("13:00")));

        assertEquals(List.of("1 10:00-13:00", "2 10:00-12:00"), moved.slots().stream()
                .map(one -> one.dayOfWeek() + " " + one.startTime() + "-" + one.endTime()).toList());
    }

    @Test
    void aClinicMustOpenBeforeItCloses() {
        assertThrows(InvalidScheduleException.class,
                () -> new ClinicHours(LocalTime.parse("15:00"), LocalTime.parse("15:00")));
    }

    @Test
    void acceptsAnEmptyScheduleThatClearsTheAgenda() {
        assertTrue(WeeklySchedule.of(SPECIALIST, List.of()).slots().isEmpty());
    }

    @Test
    void sortsSlotsByDayAndStartTime() {
        WeeklySchedule schedule = WeeklySchedule.of(SPECIALIST,
                List.of(slot(2, "09:00", "10:00"), slot(1, "13:00", "15:00"), slot(1, "08:00", "13:00")));

        assertEquals(List.of(1, 1, 2), schedule.slots().stream().map(WeeklyScheduleSlot::dayOfWeek).toList());
        assertEquals(LocalTime.parse("08:00"), schedule.slots().get(0).startTime());
    }

    @Test
    void allowsSlotsThatOnlyTouchOnTheSameDay() {
        assertEquals(2, WeeklySchedule.of(SPECIALIST,
                List.of(slot(1, "08:00", "13:00"), slot(1, "13:00", "15:00"))).slots().size());
    }

    @Test
    void allowsTheSameHoursOnDifferentDays() {
        assertEquals(2, WeeklySchedule.of(SPECIALIST,
                List.of(slot(1, "08:00", "13:00"), slot(2, "08:00", "13:00"))).slots().size());
    }

    @Test
    void rejectsOverlappingSlotsOnTheSameDay() {
        assertThrows(OverlappingScheduleException.class, () -> WeeklySchedule.of(SPECIALIST,
                List.of(slot(3, "08:00", "12:00"), slot(3, "11:00", "14:00"))));
    }

    @Test
    void rejectsDuplicatedSlots() {
        assertThrows(OverlappingScheduleException.class, () -> WeeklySchedule.of(SPECIALIST,
                List.of(slot(3, "08:00", "12:00"), slot(3, "08:00", "12:00"))));
    }

    @Test
    void rejectsASlotContainedInAnotherOne() {
        assertThrows(OverlappingScheduleException.class, () -> WeeklySchedule.of(SPECIALIST,
                List.of(slot(3, "08:00", "17:00"), slot(3, "10:00", "11:00"))));
    }

    @Test
    void rejectsStartTimeNotBeforeEndTime() {
        assertThrows(InvalidScheduleException.class,
                () -> WeeklySchedule.of(SPECIALIST, List.of(slot(1, "12:00", "12:00"))));
        assertThrows(InvalidScheduleException.class,
                () -> WeeklySchedule.of(SPECIALIST, List.of(slot(1, "13:00", "12:00"))));
    }

    @Test
    void rejectsADayOfWeekOutsideOneToSeven() {
        assertThrows(InvalidScheduleException.class,
                () -> WeeklySchedule.of(SPECIALIST, List.of(slot(0, "08:00", "09:00"))));
        assertThrows(InvalidScheduleException.class,
                () -> WeeklySchedule.of(SPECIALIST, List.of(slot(8, "08:00", "09:00"))));
    }

    @Test
    void acceptsTheFirstAndLastDayOfTheWeek() {
        assertEquals(2, WeeklySchedule.of(SPECIALIST,
                List.of(slot(1, "08:00", "09:00"), slot(7, "08:00", "09:00"))).slots().size());
    }

    @Test
    void rejectsMissingSlotsOrMissingTimes() {
        assertThrows(InvalidScheduleException.class, () -> WeeklySchedule.of(SPECIALIST, null));
        assertThrows(InvalidScheduleException.class, () -> WeeklySchedule.of(SPECIALIST,
                List.of(new SlotDefinition(1, null, LocalTime.parse("09:00")))));
    }
}
