package org.foraf.medp.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.UUID;
import org.foraf.medp.domain.BlockStatus;
import org.foraf.medp.domain.BlockType;
import org.foraf.medp.domain.InvalidBlockException;
import org.foraf.medp.domain.ScheduleBlock;
import org.junit.jupiter.api.Test;

class ScheduleBlockUnitTest {

    private static final Instant START = Instant.parse("2026-12-15T14:00:00Z");
    private static final Instant END = Instant.parse("2026-12-15T17:00:00Z");
    private static final Instant RELEASED_AT = Instant.parse("2026-12-15T10:00:00Z");

    private static ScheduleBlock block(BlockType type, Instant start, Instant end, String reason) {
        return ScheduleBlock.create(UUID.randomUUID(), type, start, end, reason, UUID.randomUUID(),
                TestData.NOW);
    }

    @Test
    void createsAnActiveBlockRecordingWhoCreatedIt() {
        UUID creator = UUID.randomUUID();

        ScheduleBlock block = ScheduleBlock.create(UUID.randomUUID(), BlockType.SURGERY, START, END,
                "Cataract", creator, TestData.NOW);

        assertTrue(block.isActive());
        assertEquals(BlockStatus.ACTIVE, block.status());
        assertEquals(creator, block.createdBy());
        assertNull(block.releasedAt());
    }

    @Test
    void rejectsAStartThatIsNotBeforeTheEnd() {
        assertThrows(InvalidBlockException.class, () -> block(BlockType.OTHER, START, START, null));
        assertThrows(InvalidBlockException.class, () -> block(BlockType.OTHER, END, START, null));
    }

    @Test
    void rejectsMissingTypeOrMissingRange() {
        assertThrows(InvalidBlockException.class, () -> block(null, START, END, null));
        assertThrows(InvalidBlockException.class, () -> block(BlockType.OTHER, null, END, null));
        assertThrows(InvalidBlockException.class, () -> block(BlockType.OTHER, START, null, null));
    }

    @Test
    void acceptsEveryBlockType() {
        for (BlockType type : BlockType.values()) {
            assertEquals(type, block(type, START, END, null).type());
        }
    }

    @Test
    void trimsTheReasonAndTreatsABlankOneAsAbsent() {
        assertEquals("Cataract", block(BlockType.SURGERY, START, END, "  Cataract ").reason());
        assertNull(block(BlockType.SURGERY, START, END, "   ").reason());
        assertNull(block(BlockType.SURGERY, START, END, null).reason());
    }

    @Test
    void releasesAnActiveBlockRecordingTheReleaseDate() {
        ScheduleBlock block = block(BlockType.ABSENCE, START, END, null);

        ScheduleBlock released = block.release(RELEASED_AT);

        assertFalse(released.isActive());
        assertEquals(BlockStatus.RELEASED, released.status());
        assertEquals(RELEASED_AT, released.releasedAt());
        assertEquals(RELEASED_AT, released.updatedAt());
        assertEquals(block.id(), released.id());
        assertEquals(block.startAt(), released.startAt());
    }

    @Test
    void releasingAnAlreadyReleasedBlockChangesNothing() {
        ScheduleBlock released = block(BlockType.ABSENCE, START, END, null).release(RELEASED_AT);

        assertSame(released, released.release(Instant.parse("2026-12-16T10:00:00Z")));
    }

    @Test
    void onlyReleasedBlocksCarryAReleaseDate() {
        UUID id = UUID.randomUUID();
        UUID specialist = UUID.randomUUID();
        UUID creator = UUID.randomUUID();

        assertThrows(InvalidBlockException.class, () -> new ScheduleBlock(id, specialist, BlockType.OTHER, START,
                END, null, BlockStatus.ACTIVE, creator, RELEASED_AT, TestData.NOW, TestData.NOW));
        assertThrows(InvalidBlockException.class, () -> new ScheduleBlock(id, specialist, BlockType.OTHER, START,
                END, null, BlockStatus.RELEASED, creator, null, TestData.NOW, TestData.NOW));
    }

    @Test
    void onlyTakesTimeTheSpecialistAttends() {
        java.time.ZoneId zone = java.time.ZoneId.of("America/Guayaquil");
        var mondayMorning = org.foraf.medp.domain.WeeklySchedule.of(java.util.UUID.randomUUID(), java.util.List.of(
                new org.foraf.medp.domain.WeeklySchedule.SlotDefinition(1, java.time.LocalTime.of(8, 0), java.time.LocalTime.of(12, 0))));
        java.util.function.BiFunction<String, String, ScheduleBlock> block = (start, end) -> ScheduleBlock.create(
                mondayMorning.specialistId(), org.foraf.medp.domain.BlockType.OTHER, java.time.Instant.parse(start),
                java.time.Instant.parse(end), null, java.util.UUID.randomUUID(), java.time.Instant.now());

        // Monday 09:00 to 10:00, and a range of days that includes that Monday.
        block.apply("2026-12-28T14:00:00Z", "2026-12-28T15:00:00Z").requireAttendedTime(mondayMorning, zone);
        block.apply("2026-12-26T14:00:00Z", "2026-12-30T15:00:00Z").requireAttendedTime(mondayMorning, zone);
        // Monday after the range, and a Tuesday.
        for (ScheduleBlock outside : java.util.List.of(block.apply("2026-12-28T17:00:00Z", "2026-12-28T18:00:00Z"),
                block.apply("2026-12-29T14:00:00Z", "2026-12-29T15:00:00Z"))) {
            org.junit.jupiter.api.Assertions.assertThrows(org.foraf.medp.domain.InvalidBlockException.class,
                    () -> outside.requireAttendedTime(mondayMorning, zone));
        }
    }

    @Test
    void refusesABlockOutsideTheWorkingHoursOfTheClinic() {
        java.time.ZoneId zone = java.time.ZoneId.of("America/Guayaquil");
        // Starts at 07:00, ends at 15:30, and a Saturday.
        for (String[] outside : new String[][] {
                {"2026-12-15T12:00:00Z", "2026-12-15T14:00:00Z"},
                {"2026-12-15T19:00:00Z", "2026-12-15T20:30:00Z"},
                {"2026-12-19T14:00:00Z", "2026-12-19T15:00:00Z"}}) {
            ScheduleBlock block = ScheduleBlock.create(java.util.UUID.randomUUID(), org.foraf.medp.domain.BlockType.OTHER,
                    java.time.Instant.parse(outside[0]), java.time.Instant.parse(outside[1]), null,
                    java.util.UUID.randomUUID(), java.time.Instant.now());
            org.junit.jupiter.api.Assertions.assertThrows(org.foraf.medp.domain.InvalidBlockException.class,
                    () -> block.requireWorkingHours(zone, org.foraf.medp.domain.ClinicHours.DEFAULT));
        }
    }
}
