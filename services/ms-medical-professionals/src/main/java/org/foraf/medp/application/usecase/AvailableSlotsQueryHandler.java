package org.foraf.medp.application.usecase;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletionException;
import org.foraf.medp.application.port.AvailabilityCache;
import org.foraf.medp.application.port.ScheduleBlockRepository;
import org.foraf.medp.application.port.ServiceCatalog;
import org.foraf.medp.application.port.SpecialistRepository;
import org.foraf.medp.application.port.WeeklyScheduleRepository;
import org.foraf.medp.domain.AvailableSlot;
import org.foraf.medp.domain.CatalogService;
import org.foraf.medp.domain.DomainException;
import org.foraf.medp.domain.InvalidSlotQueryException;
import org.foraf.medp.domain.Specialist;
import org.foraf.medp.domain.SpecialistNotFoundException;
import org.foraf.medp.domain.SlotCalculatorDomainService;
import org.springframework.stereotype.Service;

/**
 * Query side of the availability: answers from the cache when it can, otherwise computes the slots from the
 * specialist's weekly schedule and active blocks and the duration the catalog gives the service, and caches them.
 * An inactive specialist, an unavailable or incompatible service, and a range without free time are all an empty
 * answer, never an error; only an unknown specialist and a catalog outage without known data are.
 */
@Service
public class AvailableSlotsQueryHandler {

    static final int MAX_RANGE_DAYS = 31;

    private final SpecialistRepository specialists;
    private final WeeklyScheduleRepository schedules;
    private final ScheduleBlockRepository blocks;
    private final ServiceCatalog catalog;
    private final AvailabilityCache cache;
    private final SlotCalculatorDomainService calculator;
    private final Clock clock;
    private final ZoneId clinicZone;

    public AvailableSlotsQueryHandler(SpecialistRepository specialists, WeeklyScheduleRepository schedules,
                                      ScheduleBlockRepository blocks, ServiceCatalog catalog,
                                      AvailabilityCache cache, SlotCalculatorDomainService calculator, Clock clock,
                                      ZoneId clinicZone) {
        this.specialists = specialists;
        this.schedules = schedules;
        this.blocks = blocks;
        this.catalog = catalog;
        this.cache = cache;
        this.calculator = calculator;
        this.clock = clock;
        this.clinicZone = clinicZone;
    }

    public List<AvailableSlot> find(AvailableSlotsQuery query) {
        validate(query);
        Optional<List<AvailableSlot>> cached = cache.findSlots(query.specialistId(), query.serviceId(), query.from(),
                query.to());
        if (cached.isPresent()) {
            return cached.get();
        }
        Specialist specialist = specialists.findById(query.specialistId())
                .orElseThrow(() -> new SpecialistNotFoundException(query.specialistId()));
        List<AvailableSlot> slots = specialist.isActive() ? compute(specialist, query) : List.of();
        cache.putSlots(query.specialistId(), query.serviceId(), query.from(), query.to(), slots);
        return slots;
    }

    private List<AvailableSlot> compute(Specialist specialist, AvailableSlotsQuery query) {
        CatalogService service = findService(query);
        Instant rangeStart = query.from().atStartOfDay(clinicZone).toInstant();
        Instant rangeEnd = query.to().plusDays(1).atStartOfDay(clinicZone).toInstant();
        return calculator.calculate(specialist, service, schedules.findBySpecialist(specialist.id()),
                blocks.findActiveOverlapping(specialist.id(), rangeStart, rangeEnd), query.from(), query.to(),
                clinicZone, clock.instant());
    }

    /** Null when the catalog reports the service as not available. */
    private CatalogService findService(AvailableSlotsQuery query) {
        try {
            return catalog.findService(query.serviceId()).toCompletableFuture().join().orElse(null);
        } catch (CompletionException failure) {
            if (failure.getCause() instanceof DomainException domainFailure) {
                throw domainFailure;
            }
            throw failure;
        }
    }

    private static void validate(AvailableSlotsQuery query) {
        if (query.from().isAfter(query.to())) {
            throw new InvalidSlotQueryException("The start date must not be after the end date");
        }
        if (ChronoUnit.DAYS.between(query.from(), query.to()) + 1 > MAX_RANGE_DAYS) {
            throw new InvalidSlotQueryException("The date range must not exceed " + MAX_RANGE_DAYS + " days");
        }
    }
}
