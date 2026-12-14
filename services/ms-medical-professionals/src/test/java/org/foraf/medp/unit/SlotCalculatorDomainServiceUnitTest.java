package org.foraf.medp.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.foraf.medp.domain.AvailableSlot;
import org.foraf.medp.domain.BlockType;
import org.foraf.medp.domain.CatalogService;
import org.foraf.medp.domain.ScheduleBlock;
import org.foraf.medp.domain.SlotCalculatorDomainService;
import org.foraf.medp.domain.Specialist;
import org.foraf.medp.domain.SpecialistStatus;
import org.foraf.medp.domain.Specialty;
import org.foraf.medp.domain.WeeklySchedule;
import org.foraf.medp.domain.WeeklySchedule.SlotDefinition;
import org.junit.jupiter.api.Test;

class SlotCalculatorDomainServiceUnitTest {

    private static final ZoneId GUAYAQUIL = ZoneId.of("America/Guayaquil");
    private static final Instant NOW = Instant.parse("2030-01-01T00:00:00Z");
    /** A Monday; 08:00 in Guayaquil (UTC-5) is 13:00Z. */
    private static final LocalDate MONDAY = LocalDate.of(2030, 1, 7);

    private final SlotCalculatorDomainService calculator = new SlotCalculatorDomainService();
    private final Specialty retina = new Specialty(UUID.randomUUID(), "Retina", true);
    private final Specialty glaucoma = new Specialty(UUID.randomUUID(), "Glaucoma", true);
    private final Specialty cornea = new Specialty(UUID.randomUUID(), "Cornea", true);
    private final Specialist specialist = specialist(SpecialistStatus.ACTIVE, retina);

    private Specialist specialist(SpecialistStatus status, Specialty... specialties) {
        return new Specialist(UUID.randomUUID(), UUID.randomUUID(), "Valeria Mendoza", "MSP-OFT-0891", null, status,
                List.of(specialties), Set.of(), NOW, NOW);
    }

    private CatalogService service(int minutes, boolean active) {
        return new CatalogService(UUID.randomUUID(), minutes, active, retina.id(), Set.of(glaucoma.id()));
    }

    private WeeklySchedule schedule(Specialist owner, SlotDefinition... windows) {
        return WeeklySchedule.of(owner.id(), List.of(windows));
    }

    private static SlotDefinition window(int dayOfWeek, String start, String end) {
        return new SlotDefinition(dayOfWeek, LocalTime.parse(start), LocalTime.parse(end));
    }

    private ScheduleBlock block(String startAt, String endAt) {
        return ScheduleBlock.create(specialist.id(), BlockType.OTHER, Instant.parse(startAt), Instant.parse(endAt),
                null, UUID.randomUUID(), NOW);
    }

    private List<AvailableSlot> calculate(Specialist who, CatalogService service, WeeklySchedule schedule,
                                          List<ScheduleBlock> blocks, LocalDate from, LocalDate to, ZoneId zone,
                                          Instant now) {
        return calculator.calculate(who, service, schedule, blocks, from, to, zone, now);
    }

    // --- selected services

    @Test
    void onlyTheSelectedServicesHaveSlotsOnceTheSpecialistSelectsAny() {
        CatalogService selected = service(30, true);
        Specialist selective = specialist.withServices(Set.of(selected.id()));
        WeeklySchedule monday = schedule(selective, window(1, "08:00", "09:00"));

        assertEquals(2, calculate(selective, selected, monday, List.of(), MONDAY, MONDAY, GUAYAQUIL, NOW).size());
        assertTrue(calculate(selective, service(30, true), monday, List.of(), MONDAY, MONDAY, GUAYAQUIL, NOW)
                .isEmpty());
    }

    // --- segmentation

    @Test
    void cutsAWindowIntoConsecutiveSlotsOfTheServiceDuration() {
        List<AvailableSlot> slots = calculate(specialist, service(30, true),
                schedule(specialist, window(1, "08:00", "10:00")), List.of(), MONDAY, MONDAY, GUAYAQUIL, NOW);

        assertEquals(4, slots.size());
        assertEquals(new AvailableSlot(Instant.parse("2030-01-07T13:00:00Z"), Instant.parse("2030-01-07T13:30:00Z")),
                slots.get(0));
        assertEquals(Instant.parse("2030-01-07T15:00:00Z"), slots.get(3).endAt());
    }

    @Test
    void dropsTheRemainderThatCannotFitAWholeSlot() {
        List<AvailableSlot> slots = calculate(specialist, service(45, true),
                schedule(specialist, window(1, "08:00", "10:00")), List.of(), MONDAY, MONDAY, GUAYAQUIL, NOW);

        assertEquals(2, slots.size());
        assertEquals(Instant.parse("2030-01-07T14:30:00Z"), slots.get(1).endAt());
    }

    @Test
    void aWindowShorterThanTheServiceYieldsNothing() {
        assertTrue(calculate(specialist, service(90, true), schedule(specialist, window(1, "08:00", "09:00")),
                List.of(), MONDAY, MONDAY, GUAYAQUIL, NOW).isEmpty());
    }

    @Test
    void windowsOfTheSameDayAreSegmentedSeparatelyEvenWhenTheyTouch() {
        List<AvailableSlot> slots = calculate(specialist, service(45, true),
                schedule(specialist, window(1, "08:00", "09:00"), window(1, "09:00", "10:00")), List.of(), MONDAY,
                MONDAY, GUAYAQUIL, NOW);

        assertEquals(2, slots.size());
        assertEquals(Instant.parse("2030-01-07T14:00:00Z"), slots.get(1).startAt());
    }

    @Test
    void onlyTheWeekdaysOfTheScheduleInsideTheRangeProduceSlotsAndTheyAreOrdered() {
        WeeklySchedule weekly = schedule(specialist, window(3, "09:00", "10:00"), window(1, "14:00", "15:00"),
                window(1, "08:00", "09:00"));

        List<AvailableSlot> slots = calculate(specialist, service(30, true), weekly, List.of(), MONDAY,
                MONDAY.plusDays(7), GUAYAQUIL, NOW);

        assertEquals(10, slots.size());
        assertEquals(slots.stream().sorted(Comparator.comparing(AvailableSlot::startAt)).toList(), slots);
    }

    @Test
    void anEmptyScheduleOrAnInvertedRangeYieldsNothing() {
        assertTrue(calculate(specialist, service(30, true), schedule(specialist), List.of(), MONDAY, MONDAY,
                GUAYAQUIL, NOW).isEmpty());
        assertTrue(calculate(specialist, service(30, true), schedule(specialist, window(1, "08:00", "10:00")),
                List.of(), MONDAY, MONDAY.minusDays(1), GUAYAQUIL, NOW).isEmpty());
    }

    // --- blocks

    @Test
    void activeBlocksAreSubtractedAndTheGridRestartsWhereTheyEnd() {
        ScheduleBlock middle = block("2030-01-07T13:45:00Z", "2030-01-07T14:30:00Z");

        List<AvailableSlot> slots = calculate(specialist, service(30, true),
                schedule(specialist, window(1, "08:00", "12:00")), List.of(middle), MONDAY, MONDAY, GUAYAQUIL, NOW);

        assertEquals(6, slots.size());
        assertEquals(Instant.parse("2030-01-07T13:00:00Z"), slots.get(0).startAt());
        assertEquals(Instant.parse("2030-01-07T14:30:00Z"), slots.get(1).startAt());
        assertTrue(slots.stream().noneMatch(slot -> slot.startAt().equals(Instant.parse("2030-01-07T13:30:00Z"))));
    }

    @Test
    void releasedBlocksAreIgnored() {
        ScheduleBlock released = block("2030-01-07T13:00:00Z", "2030-01-07T15:00:00Z").release(NOW);

        assertEquals(4, calculate(specialist, service(30, true), schedule(specialist, window(1, "08:00", "10:00")),
                List.of(released), MONDAY, MONDAY, GUAYAQUIL, NOW).size());
    }

    @Test
    void aBlockCoveringTheWholeWindowLeavesNoSlots() {
        ScheduleBlock all = block("2030-01-07T00:00:00Z", "2030-01-08T00:00:00Z");

        assertTrue(calculate(specialist, service(30, true), schedule(specialist, window(1, "08:00", "10:00")),
                List.of(all), MONDAY, MONDAY, GUAYAQUIL, NOW).isEmpty());
    }

    @Test
    void blocksOutsideTheWindowOrTouchingItsEdgesRemoveNothing() {
        ScheduleBlock before = block("2030-01-07T12:00:00Z", "2030-01-07T13:00:00Z");
        ScheduleBlock after = block("2030-01-07T15:00:00Z", "2030-01-07T16:00:00Z");

        assertEquals(4, calculate(specialist, service(30, true), schedule(specialist, window(1, "08:00", "10:00")),
                List.of(before, after), MONDAY, MONDAY, GUAYAQUIL, NOW).size());
    }

    @Test
    void blocksThatPartiallyOverlapEachOtherAreAllSubtracted() {
        List<ScheduleBlock> blocks = List.of(block("2030-01-07T13:20:00Z", "2030-01-07T13:50:00Z"),
                block("2030-01-07T13:40:00Z", "2030-01-07T14:10:00Z"));

        List<AvailableSlot> slots = calculate(specialist, service(30, true),
                schedule(specialist, window(1, "08:00", "10:00")), blocks, MONDAY, MONDAY, GUAYAQUIL, NOW);

        // 13:00-13:20 is too short for a slot; the blocks together cover 13:20-14:10, so only 14:10-14:40 fits.
        assertEquals(1, slots.size());
        assertEquals(new AvailableSlot(Instant.parse("2030-01-07T14:10:00Z"), Instant.parse("2030-01-07T14:40:00Z")),
                slots.get(0));
    }

    // --- time

    @Test
    void slotsThatDoNotStartAfterNowAreNotOffered() {
        List<AvailableSlot> slots = calculate(specialist, service(30, true),
                schedule(specialist, window(1, "08:00", "10:00")), List.of(), MONDAY, MONDAY, GUAYAQUIL,
                Instant.parse("2030-01-07T13:30:00Z"));

        assertEquals(2, slots.size());
        assertEquals(Instant.parse("2030-01-07T14:00:00Z"), slots.get(0).startAt());
    }

    @Test
    void aRangeInThePastYieldsNothing() {
        assertTrue(calculate(specialist, service(30, true), schedule(specialist, window(1, "08:00", "10:00")),
                List.of(), MONDAY, MONDAY, GUAYAQUIL, Instant.parse("2031-01-01T00:00:00Z")).isEmpty());
    }

    @Test
    void theWindowIsInterpretedInTheClinicTimeZone() {
        List<AvailableSlot> slots = calculate(specialist, service(60, true),
                schedule(specialist, window(1, "08:00", "09:00")), List.of(), MONDAY, MONDAY, ZoneId.of("UTC"), NOW);

        assertEquals(Instant.parse("2030-01-07T08:00:00Z"), slots.get(0).startAt());
    }

    @Test
    void theSpringForwardGapShortensTheWindowInRealTime() {
        ZoneId newYork = ZoneId.of("America/New_York");
        // Sunday 2030-03-10: clocks jump from 02:00 to 03:00, so 01:00-04:00 local lasts two real hours.
        Specialist doctor = specialist(SpecialistStatus.ACTIVE, retina);

        List<AvailableSlot> slots = calculate(doctor, service(60, true),
                schedule(doctor, window(7, "01:00", "04:00")), List.of(), LocalDate.of(2030, 3, 10),
                LocalDate.of(2030, 3, 10), newYork, NOW);

        assertEquals(2, slots.size());
        assertEquals(Instant.parse("2030-03-10T06:00:00Z"), slots.get(0).startAt());
        assertEquals(Instant.parse("2030-03-10T08:00:00Z"), slots.get(1).endAt());
    }

    @Test
    void theFallBackRepeatedHourLengthensTheWindowInRealTime() {
        ZoneId newYork = ZoneId.of("America/New_York");
        // Sunday 2030-11-03: 01:00-02:00 happens twice, so 00:00-03:00 local lasts four real hours.
        Specialist doctor = specialist(SpecialistStatus.ACTIVE, retina);

        List<AvailableSlot> slots = calculate(doctor, service(60, true),
                schedule(doctor, window(7, "00:00", "03:00")), List.of(), LocalDate.of(2030, 11, 3),
                LocalDate.of(2030, 11, 3), newYork, NOW);

        assertEquals(4, slots.size());
    }

    // --- empty results

    @Test
    void anInactiveSpecialistHasNoSlots() {
        Specialist inactive = specialist(SpecialistStatus.INACTIVE, retina);

        assertTrue(calculate(inactive, service(30, true), schedule(inactive, window(1, "08:00", "10:00")), List.of(),
                MONDAY, MONDAY, GUAYAQUIL, NOW).isEmpty());
    }

    @Test
    void anUnavailableServiceHasNoSlots() {
        WeeklySchedule weekly = schedule(specialist, window(1, "08:00", "10:00"));

        assertTrue(calculate(specialist, null, weekly, List.of(), MONDAY, MONDAY, GUAYAQUIL, NOW).isEmpty());
        assertTrue(calculate(specialist, service(30, false), weekly, List.of(), MONDAY, MONDAY, GUAYAQUIL, NOW)
                .isEmpty());
    }

    @Test
    void aSpecialistWhoseSpecialtiesDoNotMatchTheServiceHasNoSlots() {
        Specialist other = specialist(SpecialistStatus.ACTIVE, cornea);

        assertTrue(calculate(other, service(30, true), schedule(other, window(1, "08:00", "10:00")), List.of(),
                MONDAY, MONDAY, GUAYAQUIL, NOW).isEmpty());
    }

    @Test
    void aSpecialistWithACompatibleSpecialtyOrAnyOfSeveralGetsSlots() {
        Specialist compatible = specialist(SpecialistStatus.ACTIVE, cornea, glaucoma);

        assertEquals(4, calculate(compatible, service(30, true), schedule(compatible, window(1, "08:00", "10:00")),
                List.of(), MONDAY, MONDAY, GUAYAQUIL, NOW).size());
    }
}
