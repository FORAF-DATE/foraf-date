package org.foraf.medp.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import org.foraf.medp.application.port.AvailabilityCache;
import org.foraf.medp.application.port.ScheduleBlockRepository;
import org.foraf.medp.application.port.ServiceCatalog;
import org.foraf.medp.application.port.SpecialistRepository;
import org.foraf.medp.application.port.WeeklyScheduleRepository;
import org.foraf.medp.application.usecase.AvailableSlotsQuery;
import org.foraf.medp.application.usecase.AvailableSlotsQueryHandler;
import org.foraf.medp.domain.AvailableSlot;
import org.foraf.medp.domain.CatalogService;
import org.foraf.medp.domain.InvalidSlotQueryException;
import org.foraf.medp.domain.ServiceCatalogUnavailableException;
import org.foraf.medp.domain.SlotCalculatorDomainService;
import org.foraf.medp.domain.Specialist;
import org.foraf.medp.domain.SpecialistNotFoundException;
import org.foraf.medp.domain.SpecialistStatus;
import org.foraf.medp.domain.Specialty;
import org.foraf.medp.domain.WeeklySchedule;
import org.foraf.medp.domain.WeeklySchedule.SlotDefinition;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AvailableSlotsQueryHandlerUnitTest {

    private static final ZoneId CLINIC_ZONE = ZoneId.of("America/Guayaquil");
    private static final Instant NOW = Instant.parse("2030-01-01T00:00:00Z");
    /** A Monday; 08:00 in Guayaquil is 13:00Z. */
    private static final LocalDate MONDAY = LocalDate.of(2030, 1, 7);

    private SpecialistRepository specialists;
    private WeeklyScheduleRepository schedules;
    private ScheduleBlockRepository blocks;
    private ServiceCatalog catalog;
    private AvailabilityCache cache;
    private AvailableSlotsQueryHandler handler;

    private final Specialty retina = new Specialty(UUID.randomUUID(), "Retina", true);
    private final UUID serviceId = UUID.randomUUID();
    private Specialist specialist;
    private AvailableSlotsQuery query;

    @BeforeEach
    void setUp() {
        specialists = mock(SpecialistRepository.class);
        schedules = mock(WeeklyScheduleRepository.class);
        blocks = mock(ScheduleBlockRepository.class);
        catalog = mock(ServiceCatalog.class);
        cache = mock(AvailabilityCache.class);
        handler = new AvailableSlotsQueryHandler(specialists, schedules, blocks, catalog, cache,
                new SlotCalculatorDomainService(), Clock.fixed(NOW, ZoneOffset.UTC), CLINIC_ZONE);
        specialist = new Specialist(UUID.randomUUID(), UUID.randomUUID(), "Valeria Mendoza", "MSP-OFT-0891", null,
                SpecialistStatus.ACTIVE, List.of(retina), Set.of(), NOW, NOW);
        query = new AvailableSlotsQuery(specialist.id(), serviceId, MONDAY, MONDAY);
        when(cache.findSlots(any(), any(), any(), any())).thenReturn(Optional.empty());
        when(specialists.findById(specialist.id())).thenReturn(Optional.of(specialist));
        when(schedules.findBySpecialist(specialist.id())).thenReturn(WeeklySchedule.of(specialist.id(),
                List.of(new SlotDefinition(1, LocalTime.of(8, 0), LocalTime.of(10, 0)))));
        when(blocks.findActiveOverlapping(any(), any(), any())).thenReturn(List.of());
        when(catalog.findService(serviceId)).thenReturn(CompletableFuture.completedFuture(Optional.of(
                new CatalogService(serviceId, 30, true, retina.id(), Set.of()))));
    }

    // --- range validation

    @Test
    void rejectsAStartDateAfterTheEndDateWithoutConsultingAnything() {
        assertThrows(InvalidSlotQueryException.class,
                () -> handler.find(new AvailableSlotsQuery(specialist.id(), serviceId, MONDAY, MONDAY.minusDays(1))));

        verifyNoInteractions(cache, specialists, schedules, blocks, catalog);
    }

    @Test
    void rejectsARangeOfMoreThan31DaysAndAcceptsExactly31() {
        assertThrows(InvalidSlotQueryException.class,
                () -> handler.find(new AvailableSlotsQuery(specialist.id(), serviceId, MONDAY, MONDAY.plusDays(31))));

        handler.find(new AvailableSlotsQuery(specialist.id(), serviceId, MONDAY, MONDAY.plusDays(30)));
        verify(cache).findSlots(specialist.id(), serviceId, MONDAY, MONDAY.plusDays(30));
    }

    // --- cache

    @Test
    void aCacheHitIsReturnedWithoutTouchingTheDatabaseOrTheCatalog() {
        List<AvailableSlot> cached = List.of(new AvailableSlot(Instant.parse("2030-01-07T13:00:00Z"),
                Instant.parse("2030-01-07T13:30:00Z")));
        when(cache.findSlots(specialist.id(), serviceId, MONDAY, MONDAY)).thenReturn(Optional.of(cached));

        assertEquals(cached, handler.find(query));

        verifyNoInteractions(specialists, schedules, blocks, catalog);
        verify(cache, never()).putSlots(any(), any(), any(), any(), any());
    }

    @Test
    void aCacheMissComputesTheSlotsAndCachesThem() {
        List<AvailableSlot> slots = handler.find(query);

        assertEquals(4, slots.size());
        assertEquals(Instant.parse("2030-01-07T13:00:00Z"), slots.get(0).startAt());
        verify(cache).putSlots(specialist.id(), serviceId, MONDAY, MONDAY, slots);
    }

    @Test
    void looksUpTheBlocksOfTheWholeRangeInTheClinicTimeZone() {
        handler.find(new AvailableSlotsQuery(specialist.id(), serviceId, MONDAY, MONDAY.plusDays(2)));

        verify(blocks).findActiveOverlapping(specialist.id(), Instant.parse("2030-01-07T05:00:00Z"),
                Instant.parse("2030-01-10T05:00:00Z"));
    }

    @Test
    void anEmptyResultIsCachedToo() {
        when(schedules.findBySpecialist(specialist.id())).thenReturn(new WeeklySchedule(specialist.id(), List.of()));

        assertTrue(handler.find(query).isEmpty());

        verify(cache).putSlots(specialist.id(), serviceId, MONDAY, MONDAY, List.of());
    }

    // --- empty answers

    @Test
    void anInactiveSpecialistHasNoSlotsAndTheCatalogIsNotAsked() {
        when(specialists.findById(specialist.id())).thenReturn(Optional.of(
                specialist.withStatus(SpecialistStatus.INACTIVE, NOW)));

        assertTrue(handler.find(query).isEmpty());

        verifyNoInteractions(catalog, schedules, blocks);
        verify(cache).putSlots(specialist.id(), serviceId, MONDAY, MONDAY, List.of());
    }

    @Test
    void aServiceTheCatalogDoesNotReportHasNoSlots() {
        when(catalog.findService(serviceId)).thenReturn(CompletableFuture.completedFuture(Optional.empty()));

        assertTrue(handler.find(query).isEmpty());

        verify(cache).putSlots(specialist.id(), serviceId, MONDAY, MONDAY, List.of());
    }

    @Test
    void aServiceThatTheSpecialistCannotPerformHasNoSlots() {
        when(catalog.findService(serviceId)).thenReturn(CompletableFuture.completedFuture(Optional.of(
                new CatalogService(serviceId, 30, true, UUID.randomUUID(), Set.of()))));

        assertTrue(handler.find(query).isEmpty());
    }

    // --- failures

    @Test
    void anUnknownSpecialistIsNotFoundAndNothingIsCached() {
        UUID unknown = UUID.randomUUID();
        when(specialists.findById(unknown)).thenReturn(Optional.empty());

        assertThrows(SpecialistNotFoundException.class,
                () -> handler.find(new AvailableSlotsQuery(unknown, serviceId, MONDAY, MONDAY)));

        verify(cache, never()).putSlots(any(), any(), any(), any(), any());
        verifyNoInteractions(catalog);
    }

    @Test
    void aCatalogOutageWithoutKnownDataIsReportedAndNothingIsCached() {
        when(catalog.findService(serviceId)).thenReturn(CompletableFuture.failedFuture(
                new ServiceCatalogUnavailableException("MS-ServiceCatalog is unavailable", new RuntimeException())));

        assertThrows(ServiceCatalogUnavailableException.class, () -> handler.find(query));

        verify(cache, never()).putSlots(any(), any(), any(), any(), any());
    }

    @Test
    void anUnexpectedCatalogFailureIsNotHiddenAndNothingIsCached() {
        when(catalog.findService(serviceId)).thenReturn(CompletableFuture.failedFuture(new IllegalStateException("boom")));

        assertThrows(CompletionException.class, () -> handler.find(query));

        verify(cache, never()).putSlots(any(), any(), any(), any(), any());
    }
}
