package org.foraf.medp.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.foraf.medp.application.port.AgendaUpdateNotifier;
import org.foraf.medp.application.port.AvailabilityCache;
import org.foraf.medp.application.port.AvailabilityEventPublisher;
import org.foraf.medp.application.port.ScheduleBlockRepository;
import org.foraf.medp.application.port.SpecialistRepository;
import org.foraf.medp.application.port.WeeklyScheduleRepository;
import org.foraf.medp.application.usecase.CreateScheduleBlockCommand;
import org.foraf.medp.application.usecase.ReleaseScheduleBlockCommand;
import org.foraf.medp.application.usecase.ReplaceWeeklyScheduleCommand;
import org.foraf.medp.application.usecase.ScheduleCommandHandler;
import org.foraf.medp.domain.AgendaAccessDeniedException;
import org.foraf.medp.domain.AvailabilityBlockedEvent;
import org.foraf.medp.domain.AvailabilityUpdatedEvent;
import org.foraf.medp.domain.BlockStatus;
import org.foraf.medp.domain.BlockType;
import org.foraf.medp.domain.Caller;
import org.foraf.medp.domain.CallerRole;
import org.foraf.medp.domain.InvalidBlockException;
import org.foraf.medp.domain.InvalidScheduleException;
import org.foraf.medp.domain.OverlappingBlockException;
import org.foraf.medp.domain.ScheduleBlock;
import org.foraf.medp.domain.ScheduleBlockNotFoundException;
import org.foraf.medp.domain.Specialist;
import org.foraf.medp.domain.SpecialistNotFoundException;
import org.foraf.medp.domain.SpecialistStatus;
import org.foraf.medp.domain.WeeklySchedule;
import org.foraf.medp.domain.WeeklySchedule.SlotDefinition;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionOperations;

class ScheduleCommandHandlerUnitTest {

    private static final Instant START = Instant.parse("2026-12-15T14:00:00Z");
    private static final Instant END = Instant.parse("2026-12-15T17:00:00Z");

    private SpecialistRepository specialists;
    private WeeklyScheduleRepository schedules;
    private ScheduleBlockRepository blocks;
    private AvailabilityCache cache;
    private AvailabilityEventPublisher events;
    private AgendaUpdateNotifier agendaNotifier;
    private ScheduleCommandHandler handler;

    private UUID ownerUserId;
    private Specialist specialist;
    private Caller admin;
    private Caller owner;

    @BeforeEach
    void setUp() {
        specialists = mock(SpecialistRepository.class);
        schedules = mock(WeeklyScheduleRepository.class);
        blocks = mock(ScheduleBlockRepository.class);
        cache = mock(AvailabilityCache.class);
        events = mock(AvailabilityEventPublisher.class);
        agendaNotifier = mock(AgendaUpdateNotifier.class);
        handler = new ScheduleCommandHandler(specialists, schedules, blocks, cache, events, agendaNotifier,
                TransactionOperations.withoutTransaction());
        ownerUserId = UUID.randomUUID();
        specialist = TestData.specialist(ownerUserId, SpecialistStatus.ACTIVE);
        admin = new Caller(UUID.randomUUID(), CallerRole.ADMIN);
        owner = new Caller(ownerUserId, CallerRole.OPHTHALMOLOGIST);
        when(specialists.findById(specialist.id())).thenReturn(Optional.of(specialist));
    }

    private ReplaceWeeklyScheduleCommand replace(Caller caller, List<SlotDefinition> slots) {
        return new ReplaceWeeklyScheduleCommand(caller, specialist.id(), slots);
    }

    private CreateScheduleBlockCommand create(Caller caller, Instant start, Instant end) {
        return new CreateScheduleBlockCommand(caller, specialist.id(), BlockType.SURGERY, start, end, "Cataract");
    }

    private static List<SlotDefinition> mondayMorning() {
        return List.of(new SlotDefinition(1, LocalTime.parse("08:00"), LocalTime.parse("13:00")));
    }

    private static List<SlotDefinition> invalidDay() {
        return List.of(new SlotDefinition(9, LocalTime.parse("08:00"), LocalTime.parse("09:00")));
    }

    private static Caller stranger() {
        return new Caller(UUID.randomUUID(), CallerRole.OPHTHALMOLOGIST);
    }

    // --- weekly schedule

    @Test
    void theOwnerReplacesTheirSchedule() {
        WeeklySchedule saved = handler.replaceWeeklySchedule(replace(owner, mondayMorning()));

        verify(schedules).replace(saved);
        verify(cache).evictSpecialist(specialist.id());
        ArgumentCaptor<AvailabilityUpdatedEvent> event = ArgumentCaptor.forClass(AvailabilityUpdatedEvent.class);
        verify(events).publishUpdated(event.capture());
        assertEquals(specialist.id(), event.getValue().specialistId());
        assertNull(event.getValue().affectedFrom());
    }

    @Test
    void aDeactivatedOwnerCannotChangeTheAgendaButAnAdminCan() {
        Specialist inactive = TestData.specialist(ownerUserId, SpecialistStatus.INACTIVE);
        when(specialists.findById(inactive.id())).thenReturn(Optional.of(inactive));
        Caller deactivatedOwner = new Caller(ownerUserId, CallerRole.OPHTHALMOLOGIST);

        assertThrows(AgendaAccessDeniedException.class, () -> handler.replaceWeeklySchedule(
                new ReplaceWeeklyScheduleCommand(deactivatedOwner, inactive.id(), mondayMorning())));
        assertThrows(AgendaAccessDeniedException.class, () -> handler.createBlock(new CreateScheduleBlockCommand(
                deactivatedOwner, inactive.id(), BlockType.SURGERY, START, END, "Cataract")));
        assertThrows(AgendaAccessDeniedException.class, () -> handler.releaseBlock(
                new ReleaseScheduleBlockCommand(deactivatedOwner, inactive.id(), UUID.randomUUID())));
        verifyNoInteractions(schedules, blocks, events, cache, agendaNotifier);

        handler.replaceWeeklySchedule(new ReplaceWeeklyScheduleCommand(admin, inactive.id(), mondayMorning()));
        verify(schedules).replace(any());
    }

    @Test
    void anAdminReplacesAnyScheduleAndAnEmptyOneClearsTheAgenda() {
        WeeklySchedule saved = handler.replaceWeeklySchedule(replace(admin, List.of()));

        assertTrue(saved.slots().isEmpty());
        verify(schedules).replace(saved);
    }

    @Test
    void aStrangerOrAPatientCannotReplaceTheScheduleAndNothingIsPersisted() {
        Caller patient = new Caller(ownerUserId, CallerRole.PATIENT);

        assertThrows(AgendaAccessDeniedException.class,
                () -> handler.replaceWeeklySchedule(replace(stranger(), mondayMorning())));
        assertThrows(AgendaAccessDeniedException.class,
                () -> handler.replaceWeeklySchedule(replace(patient, mondayMorning())));

        verifyNoInteractions(schedules, cache, events);
    }

    @Test
    void authorizationIsCheckedBeforeThePayloadIsValidated() {
        assertThrows(AgendaAccessDeniedException.class,
                () -> handler.replaceWeeklySchedule(replace(stranger(), invalidDay())));
    }

    @Test
    void anInvalidScheduleIsRejectedWithoutPersistingNorNotifying() {
        assertThrows(InvalidScheduleException.class,
                () -> handler.replaceWeeklySchedule(replace(admin, invalidDay())));

        verifyNoInteractions(schedules, cache, events);
    }

    @Test
    void aMissingSpecialistIsReportedBeforeAnyPermissionCheck() {
        UUID missing = UUID.randomUUID();
        when(specialists.findById(missing)).thenReturn(Optional.empty());

        assertThrows(SpecialistNotFoundException.class, () -> handler.replaceWeeklySchedule(
                new ReplaceWeeklyScheduleCommand(stranger(), missing, mondayMorning())));
    }

    // --- block creation

    @Test
    void createsABlockRecordedUnderTheCallerEvictsTheCacheAndPublishesTheEvent() {
        ScheduleBlock block = handler.createBlock(create(owner, START, END));

        assertEquals(ownerUserId, block.createdBy());
        assertEquals(BlockStatus.ACTIVE, block.status());
        verify(blocks).create(block);
        verify(cache).evictSpecialist(specialist.id());
        ArgumentCaptor<AvailabilityBlockedEvent> event = ArgumentCaptor.forClass(AvailabilityBlockedEvent.class);
        verify(events).publishBlocked(event.capture());
        assertEquals(block.id(), event.getValue().blockId());
        assertEquals(START, event.getValue().startAt());
        assertEquals(END, event.getValue().endAt());
        assertEquals("Cataract", event.getValue().reason());
    }

    @Test
    void rejectsAnInvalidRangeWithoutPersistingNorNotifying() {
        assertThrows(InvalidBlockException.class, () -> handler.createBlock(create(admin, END, START)));
        assertThrows(InvalidBlockException.class, () -> handler.createBlock(create(admin, START, START)));

        verifyNoInteractions(blocks, cache, events);
    }

    @Test
    void anOverlapReportedByTheRepositoryLeavesNoCacheEvictionNorEvent() {
        doThrow(new OverlappingBlockException(specialist.id())).when(blocks).create(any());

        assertThrows(OverlappingBlockException.class, () -> handler.createBlock(create(admin, START, END)));

        verifyNoInteractions(cache, events);
    }

    @Test
    void aStrangerCannotCreateABlock() {
        assertThrows(AgendaAccessDeniedException.class, () -> handler.createBlock(create(stranger(), START, END)));

        verifyNoInteractions(blocks, cache, events);
    }

    // --- block release

    private ScheduleBlock activeBlock() {
        return ScheduleBlock.create(specialist.id(), BlockType.TRAINING, START, END, null, ownerUserId,
                TestData.NOW);
    }

    @Test
    void releasesAnActiveBlockEvictsTheCacheAndPublishesTheAffectedRange() {
        ScheduleBlock active = activeBlock();
        when(blocks.findById(active.id())).thenReturn(Optional.of(active));

        ScheduleBlock released = handler.releaseBlock(new ReleaseScheduleBlockCommand(owner, specialist.id(),
                active.id()));

        assertEquals(BlockStatus.RELEASED, released.status());
        assertNotNull(released.releasedAt());
        verify(blocks).update(released);
        verify(cache).evictSpecialist(specialist.id());
        ArgumentCaptor<AvailabilityUpdatedEvent> event = ArgumentCaptor.forClass(AvailabilityUpdatedEvent.class);
        verify(events).publishUpdated(event.capture());
        assertEquals(START, event.getValue().affectedFrom());
        assertEquals(END, event.getValue().affectedTo());
    }

    @Test
    void releasingAnAlreadyReleasedBlockIsANoOp() {
        ScheduleBlock released = activeBlock().release(Instant.parse("2026-12-15T10:00:00Z"));
        when(blocks.findById(released.id())).thenReturn(Optional.of(released));

        ScheduleBlock result = handler.releaseBlock(new ReleaseScheduleBlockCommand(admin, specialist.id(),
                released.id()));

        assertSame(released, result);
        verify(blocks, never()).update(any());
        verifyNoInteractions(cache, events);
    }

    @Test
    void aMissingBlockOrOneOfAnotherSpecialistIsNotFound() {
        ScheduleBlock foreign = ScheduleBlock.create(UUID.randomUUID(), BlockType.OTHER, START, END, null,
                UUID.randomUUID(), TestData.NOW);
        when(blocks.findById(foreign.id())).thenReturn(Optional.of(foreign));
        UUID unknown = UUID.randomUUID();
        when(blocks.findById(unknown)).thenReturn(Optional.empty());

        assertThrows(ScheduleBlockNotFoundException.class,
                () -> handler.releaseBlock(new ReleaseScheduleBlockCommand(admin, specialist.id(), foreign.id())));
        assertThrows(ScheduleBlockNotFoundException.class,
                () -> handler.releaseBlock(new ReleaseScheduleBlockCommand(admin, specialist.id(), unknown)));

        verify(blocks, never()).update(any());
        verifyNoInteractions(cache, events);
    }

    @Test
    void aStrangerCannotReleaseABlock() {
        assertThrows(AgendaAccessDeniedException.class, () -> handler.releaseBlock(
                new ReleaseScheduleBlockCommand(stranger(), specialist.id(), UUID.randomUUID())));

        verify(blocks, never()).update(any());
        verifyNoInteractions(cache, events);
    }
}
