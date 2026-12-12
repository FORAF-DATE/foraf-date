package org.foraf.medp.unit;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.foraf.medp.application.port.ScheduleBlockRepository;
import org.foraf.medp.application.port.SpecialistRepository;
import org.foraf.medp.application.port.WeeklyScheduleRepository;
import org.foraf.medp.application.usecase.ScheduleQueryHandler;
import org.foraf.medp.domain.AgendaAccessDeniedException;
import org.foraf.medp.domain.BlockStatus;
import org.foraf.medp.domain.Caller;
import org.foraf.medp.domain.CallerRole;
import org.foraf.medp.domain.ScheduleBlock;
import org.foraf.medp.domain.Specialist;
import org.foraf.medp.domain.SpecialistNotFoundException;
import org.foraf.medp.domain.SpecialistStatus;
import org.foraf.medp.domain.WeeklySchedule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ScheduleQueryHandlerUnitTest {

    private SpecialistRepository specialists;
    private WeeklyScheduleRepository schedules;
    private ScheduleBlockRepository blocks;
    private ScheduleQueryHandler handler;

    private UUID ownerUserId;
    private Specialist specialist;

    @BeforeEach
    void setUp() {
        specialists = mock(SpecialistRepository.class);
        schedules = mock(WeeklyScheduleRepository.class);
        blocks = mock(ScheduleBlockRepository.class);
        handler = new ScheduleQueryHandler(specialists, schedules, blocks);
        ownerUserId = UUID.randomUUID();
        specialist = TestData.specialist(ownerUserId, SpecialistStatus.INACTIVE);
        when(specialists.findById(specialist.id())).thenReturn(Optional.of(specialist));
    }

    private static Caller caller(UUID userId, CallerRole role) {
        return new Caller(userId, role);
    }

    @Test
    void anAdminAndTheOwnerReadTheWeeklySchedule() {
        WeeklySchedule schedule = WeeklySchedule.of(specialist.id(), List.of());
        when(schedules.findBySpecialist(specialist.id())).thenReturn(schedule);

        assertSame(schedule, handler.weeklySchedule(caller(UUID.randomUUID(), CallerRole.ADMIN), specialist.id()));
        assertSame(schedule, handler.weeklySchedule(caller(ownerUserId, CallerRole.OPHTHALMOLOGIST), specialist.id()));
    }

    @Test
    void anAdminAndTheOwnerReadTheBlocksWithTheRequestedStatus() {
        List<ScheduleBlock> active = List.of();
        when(blocks.findBySpecialist(specialist.id(), BlockStatus.ACTIVE)).thenReturn(active);
        when(blocks.findBySpecialist(specialist.id(), null)).thenReturn(List.of());

        assertSame(active, handler.blocks(caller(UUID.randomUUID(), CallerRole.ADMIN), specialist.id(), BlockStatus.ACTIVE));
        assertTrue(handler.blocks(caller(ownerUserId, CallerRole.OPHTHALMOLOGIST), specialist.id(), null).isEmpty());
    }

    @Test
    void anotherOphthalmologistOrAPatientCannotReadTheAgenda() {
        Caller stranger = caller(UUID.randomUUID(), CallerRole.OPHTHALMOLOGIST);
        Caller patient = caller(UUID.randomUUID(), CallerRole.PATIENT);

        assertThrows(AgendaAccessDeniedException.class, () -> handler.weeklySchedule(stranger, specialist.id()));
        assertThrows(AgendaAccessDeniedException.class, () -> handler.blocks(stranger, specialist.id(), null));
        assertThrows(AgendaAccessDeniedException.class, () -> handler.weeklySchedule(patient, specialist.id()));
        verifyNoInteractions(schedules, blocks);
    }

    @Test
    void anUnknownSpecialistIsNotFound() {
        UUID missing = UUID.randomUUID();
        Caller admin = caller(UUID.randomUUID(), CallerRole.ADMIN);
        when(specialists.findById(missing)).thenReturn(Optional.empty());

        assertThrows(SpecialistNotFoundException.class, () -> handler.weeklySchedule(admin, missing));
        assertThrows(SpecialistNotFoundException.class, () -> handler.blocks(admin, missing, null));
        verifyNoInteractions(schedules, blocks);
    }
}
