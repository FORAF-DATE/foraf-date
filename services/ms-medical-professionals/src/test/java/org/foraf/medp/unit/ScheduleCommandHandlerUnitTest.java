package org.foraf.medp.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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
import org.foraf.medp.application.port.ScheduleBlockRepository;
import org.foraf.medp.application.port.ScheduleEventPublisher;
import org.foraf.medp.application.port.SpecialistRepository;
import org.foraf.medp.application.port.WeeklyScheduleRepository;
import org.foraf.medp.application.usecase.CreateScheduleBlockCommand;
import org.foraf.medp.application.usecase.ReleaseScheduleBlockCommand;
import org.foraf.medp.application.usecase.ReplaceWeeklyScheduleCommand;
import org.foraf.medp.application.usecase.ScheduleCommandHandler;
import org.foraf.medp.domain.AgendaAccessDeniedException;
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
import org.springframework.transaction.support.TransactionOperations;

class ScheduleCommandHandlerUnitTest {

    private static final Instant START = Instant.parse("2026-12-15T14:00:00Z");
    private static final Instant END = Instant.parse("2026-12-15T17:00:00Z");

    private SpecialistRepository specialists;
    private WeeklyScheduleRepository schedules;
    private ScheduleBlockRepository blocks;
    private AvailabilityCache cache;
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
        agendaNotifier = mock(AgendaUpdateNotifier.class);
        eventPublisher = mock(ScheduleEventPublisher.class);
        handler = new ScheduleCommandHandler(specialists, schedules, blocks, cache, agendaNotifier,
                TransactionOperations.withoutTransaction(), eventPublisher,
                java.time.ZoneId.of("America/Guayaquil"), clinicHours());
        ownerUserId = UUID.randomUUID();
        specialist = TestData.specialist(ownerUserId, SpecialistStatus.ACTIVE);
        admin = new Caller(UUID.randomUUID(), CallerRole.ADMIN);
        owner = new Caller(ownerUserId, CallerRole.OPHTHALMOLOGIST);
        when(specialists.findById(specialist.id())).thenReturn(Optional.of(specialist));
        when(schedules.findBySpecialist(org.mockito.ArgumentMatchers.any())).thenReturn(WeeklySchedule.of(specialist.id(), List.of(
                new SlotDefinition(2, LocalTime.parse("08:00"), LocalTime.parse("15:00")))));
    }

    private ScheduleEventPublisher eventPublisher;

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
    void announcesTheDaysThatAreNoLongerAttended() {
        handler.replaceWeeklySchedule(replace(owner, mondayMorning()));

        verify(eventPublisher).publishDaysDeactivated(specialist.id(), java.util.Set.of(2));
        verify(eventPublisher).publishHoursChanged(any());
    }

    @Test
    void theOwnerReplacesTheirSchedule() {
        WeeklySchedule saved = handler.replaceWeeklySchedule(replace(owner, mondayMorning()));

        verify(schedules).replace(saved);
        verify(cache).evictSpecialist(specialist.id());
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
        verifyNoInteractions(schedules, blocks, cache, agendaNotifier);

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
    void aStrangerCannotReplaceTheScheduleAndNothingIsPersisted() {
        assertThrows(AgendaAccessDeniedException.class,
                () -> handler.replaceWeeklySchedule(replace(stranger(), mondayMorning())));

        verifyNoInteractions(schedules, cache);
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

        verifyNoInteractions(schedules, cache);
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
    void createsABlockRecordedUnderTheCallerAndEvictsTheCache() {
        ScheduleBlock block = handler.createBlock(create(owner, START, END));

        assertEquals(ownerUserId, block.createdBy());
        assertEquals(BlockStatus.ACTIVE, block.status());
        verify(blocks).create(block);
        verify(cache).evictSpecialist(specialist.id());
    }

    @Test
    void rejectsAnInvalidRangeWithoutPersistingNorNotifying() {
        assertThrows(InvalidBlockException.class, () -> handler.createBlock(create(admin, END, START)));
        assertThrows(InvalidBlockException.class, () -> handler.createBlock(create(admin, START, START)));

        verifyNoInteractions(blocks, cache);
    }

    @Test
    void anOverlapReportedByTheRepositoryLeavesNoCacheEviction() {
        doThrow(new OverlappingBlockException(specialist.id())).when(blocks).create(any());

        assertThrows(OverlappingBlockException.class, () -> handler.createBlock(create(admin, START, END)));

        verifyNoInteractions(cache);
    }

    @Test
    void aStrangerCannotCreateABlock() {
        assertThrows(AgendaAccessDeniedException.class, () -> handler.createBlock(create(stranger(), START, END)));

        verifyNoInteractions(blocks, cache);
    }

    // --- block release

    private ScheduleBlock activeBlock() {
        return ScheduleBlock.create(specialist.id(), BlockType.TRAINING, START, END, null, ownerUserId,
                TestData.NOW);
    }

    @Test
    void releasesAnActiveBlockAndEvictsTheCache() {
        ScheduleBlock active = activeBlock();
        when(blocks.findById(active.id())).thenReturn(Optional.of(active));

        ScheduleBlock released = handler.releaseBlock(new ReleaseScheduleBlockCommand(owner, specialist.id(),
                active.id()));

        assertEquals(BlockStatus.RELEASED, released.status());
        assertNotNull(released.releasedAt());
        verify(blocks).update(released);
        verify(cache).evictSpecialist(specialist.id());
    }

    @Test
    void releasingAnAlreadyReleasedBlockIsANoOp() {
        ScheduleBlock released = activeBlock().release(Instant.parse("2026-12-15T10:00:00Z"));
        when(blocks.findById(released.id())).thenReturn(Optional.of(released));

        ScheduleBlock result = handler.releaseBlock(new ReleaseScheduleBlockCommand(admin, specialist.id(),
                released.id()));

        assertSame(released, result);
        verify(blocks, never()).update(any());
        verifyNoInteractions(cache);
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
        verifyNoInteractions(cache);
    }

    @Test
    void aStrangerCannotReleaseABlock() {
        assertThrows(AgendaAccessDeniedException.class, () -> handler.releaseBlock(
                new ReleaseScheduleBlockCommand(stranger(), specialist.id(), UUID.randomUUID())));

        verify(blocks, never()).update(any());
        verifyNoInteractions(cache);
    }

    private static org.foraf.medp.application.port.ClinicHoursRepository clinicHours() {
        var repository = mock(org.foraf.medp.application.port.ClinicHoursRepository.class);
        org.mockito.Mockito.when(repository.current()).thenReturn(org.foraf.medp.domain.ClinicHours.DEFAULT);
        return repository;
    }
}
