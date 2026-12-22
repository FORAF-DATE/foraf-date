package org.foraf.medp.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Computes the slots a specialist can offer for a service: the weekly schedule windows of each date, minus the
 * active schedule blocks, cut into consecutive slots of exactly the service duration. It is pure: every input,
 * including the current instant and the clinic time zone, is passed in.
 */
public class SlotCalculatorDomainService {

    /**
     * @param service the catalog service, or {@code null} when it does not exist or is not available
     * @param from first date, inclusive, in the clinic time zone
     * @param to last date, inclusive, in the clinic time zone
     * @param now slots that do not start after this instant are not offered
     * @return the slots ordered by start; empty when the specialist is inactive, the service is unavailable or not
     *         performed by the specialist, or nothing fits
     */
    public List<AvailableSlot> calculate(Specialist specialist, CatalogService service, WeeklySchedule schedule,
                                         List<ScheduleBlock> blocks, LocalDate from, LocalDate to, ZoneId zone,
                                         Instant now) {
        Objects.requireNonNull(specialist, "specialist");
        Objects.requireNonNull(schedule, "schedule");
        Objects.requireNonNull(blocks, "blocks");
        Objects.requireNonNull(zone, "zone");
        Objects.requireNonNull(now, "now");
        if (!specialist.isActive() || service == null || !service.active()
                || !service.isPerformedBy(specialist.specialtyIds()) || !specialist.attends(service.id())) {
            return List.of();
        }
        List<ScheduleBlock> activeBlocks = blocks.stream()
                .filter(block -> block.status() == BlockStatus.ACTIVE)
                .sorted(Comparator.comparing(ScheduleBlock::startAt))
                .toList();
        long durationSeconds = service.durationMinutes() * 60L;

        List<AvailableSlot> slots = new ArrayList<>();
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            for (WeeklyScheduleSlot window : schedule.slots()) {
                if (window.dayOfWeek() != date.getDayOfWeek().getValue()) {
                    continue;
                }
                Instant windowStart = ZonedDateTime.of(date, window.startTime(), zone).toInstant();
                Instant windowEnd = ZonedDateTime.of(date, window.endTime(), zone).toInstant();
                addSlots(slots, freeIntervals(windowStart, windowEnd, activeBlocks), durationSeconds, now);
            }
        }
        slots.sort(Comparator.comparing(AvailableSlot::startAt));
        return List.copyOf(slots);
    }

    /** The parts of the window that no active block covers, in order. */
    private static List<Instant[]> freeIntervals(Instant windowStart, Instant windowEnd, List<ScheduleBlock> blocks) {
        List<Instant[]> free = new ArrayList<>();
        Instant cursor = windowStart;
        for (ScheduleBlock block : blocks) {
            if (!block.endAt().isAfter(cursor) || !block.startAt().isBefore(windowEnd)) {
                continue;
            }
            if (block.startAt().isAfter(cursor)) {
                free.add(new Instant[] {cursor, block.startAt()});
            }
            cursor = block.endAt().isAfter(cursor) ? block.endAt() : cursor;
        }
        if (cursor.isBefore(windowEnd)) {
            free.add(new Instant[] {cursor, windowEnd});
        }
        return free;
    }

    private static void addSlots(List<AvailableSlot> slots, List<Instant[]> intervals, long durationSeconds,
                                 Instant now) {
        for (Instant[] interval : intervals) {
            Instant start = interval[0];
            while (!start.plusSeconds(durationSeconds).isAfter(interval[1])) {
                Instant end = start.plusSeconds(durationSeconds);
                if (start.isAfter(now)) {
                    slots.add(new AvailableSlot(start, end));
                }
                start = end;
            }
        }
    }
}
