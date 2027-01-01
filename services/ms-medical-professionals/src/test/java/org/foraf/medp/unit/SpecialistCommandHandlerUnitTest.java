package org.foraf.medp.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.foraf.medp.application.port.AvailabilityCache;
import org.foraf.medp.application.port.SpecialistEventPublisher;
import org.foraf.medp.application.port.AgendaUpdateNotifier;
import org.foraf.medp.domain.AgendaUpdate;
import org.foraf.medp.domain.AgendaUpdateType;
import org.foraf.medp.application.port.SpecialistRepository;
import org.foraf.medp.application.usecase.ChangeSpecialistStatusCommand;
import org.foraf.medp.application.usecase.RegisterSpecialistCommand;
import org.foraf.medp.application.usecase.SpecialistCommandHandler;
import org.foraf.medp.application.usecase.SpecialtyQueryHandler;
import org.foraf.medp.application.usecase.SpecialtyServiceQueryHandler;
import org.foraf.medp.application.usecase.UpdateSpecialistCommand;
import org.foraf.medp.domain.Caller;
import org.foraf.medp.domain.CallerRole;
import org.foraf.medp.domain.DuplicateLicenseNumberException;
import org.foraf.medp.domain.InvalidSpecialistException;
import org.foraf.medp.domain.OfferedService;
import org.foraf.medp.domain.ProfileAccessDeniedException;
import org.foraf.medp.domain.ServiceCatalogUnavailableException;
import org.foraf.medp.domain.Specialist;
import org.foraf.medp.domain.SpecialistAlreadyRegisteredException;
import org.foraf.medp.domain.SpecialistNotFoundException;
import org.foraf.medp.domain.SpecialistStatus;
import org.foraf.medp.domain.SpecialistStatusChangedEvent;
import org.foraf.medp.domain.Specialty;
import org.foraf.medp.domain.SpecialtyNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionOperations;

class SpecialistCommandHandlerUnitTest {

    private final org.foraf.medp.application.port.ScheduleEventPublisher scheduleEvents =
            org.mockito.Mockito.mock(org.foraf.medp.application.port.ScheduleEventPublisher.class);

    private SpecialistRepository specialists;
    private SpecialtyQueryHandler specialties;
    private AvailabilityCache cache;
    private SpecialistEventPublisher events;
    private AgendaUpdateNotifier notifier;
    private SpecialtyServiceQueryHandler offered;
    private SpecialistCommandHandler handler;
    private Specialty retina;
    private final Caller admin = new Caller(UUID.randomUUID(), CallerRole.ADMIN);

    @BeforeEach
    void setUp() {
        specialists = mock(SpecialistRepository.class);
        specialties = mock(SpecialtyQueryHandler.class);
        cache = mock(AvailabilityCache.class);
        events = mock(SpecialistEventPublisher.class);
        notifier = mock(AgendaUpdateNotifier.class);
        offered = mock(SpecialtyServiceQueryHandler.class);
        handler = new SpecialistCommandHandler(specialists, specialties, cache, events, notifier,
                TransactionOperations.withoutTransaction(), offered,
                mock(org.foraf.medp.application.port.WeeklyScheduleRepository.class), scheduleEvents, clinicHours());
        retina = new Specialty(UUID.randomUUID(), "Retina", true);
    }

    @Test
    void announcesARegistrationToTheClientsShowingSpecialists() {
        when(specialties.find(Set.of(retina.id()), "token")).thenReturn(List.of(retina));

        Specialist specialist = handler.register(registration(Set.of(retina.id())));

        ArgumentCaptor<AgendaUpdate> update = ArgumentCaptor.forClass(AgendaUpdate.class);
        verify(notifier).notifyUpdate(update.capture());
        assertEquals(AgendaUpdateType.SPECIALIST_REGISTERED, update.getValue().type());
        assertEquals(specialist.id(), update.getValue().specialistId());
    }

    private RegisterSpecialistCommand registration(Set<UUID> specialtyIds) {
        return new RegisterSpecialistCommand(admin, UUID.randomUUID(), "Valeria Mendoza", "msp-1", "v@foraf.org",
                specialtyIds, null, "token");
    }

    private RegisterSpecialistCommand registrationBy(Caller caller, UUID authUserId) {
        return new RegisterSpecialistCommand(caller, authUserId, "Valeria Mendoza", "msp-1", "v@foraf.org",
                Set.of(retina.id()), null, "token");
    }

    @Test
    void registersAnActiveSpecialistWithItsSpecialties() {
        when(specialties.find(Set.of(retina.id()), "token")).thenReturn(List.of(retina));

        Specialist created = handler.register(registration(Set.of(retina.id())));

        assertEquals(SpecialistStatus.ACTIVE, created.status());
        assertEquals("MSP-1", created.professionalLicenseNumber());
        verify(specialists).create(created);
    }

    @Test
    void rejectsASpecialtyThatDoesNotExistWithoutPersisting() {
        when(specialties.find(any(), any())).thenReturn(List.of());

        assertThrows(SpecialtyNotFoundException.class, () -> handler.register(registration(Set.of(retina.id()))));

        verify(specialists, never()).create(any());
    }

    @Test
    void anUnavailableCatalogRejectsTheRegistrationWithoutPersisting() {
        when(specialties.find(any(), any())).thenThrow(new ServiceCatalogUnavailableException("unavailable", null));

        assertThrows(ServiceCatalogUnavailableException.class, () -> handler.register(registration(Set.of(retina.id()))));

        verifyNoInteractions(specialists);
    }

    @Test
    void rejectsAnInactiveSpecialty() {
        Specialty inactive = new Specialty(retina.id(), "Retina", false);
        when(specialties.find(any(), any())).thenReturn(List.of(inactive));

        assertThrows(SpecialtyNotFoundException.class, () -> handler.register(registration(Set.of(retina.id()))));
    }

    @Test
    void propagatesADuplicatedLicenseNumberFromTheRepository() {
        when(specialties.find(any(), any())).thenReturn(List.of(retina));
        doThrow(new DuplicateLicenseNumberException("MSP-1")).when(specialists).create(any());

        assertThrows(DuplicateLicenseNumberException.class,
                () -> handler.register(registration(Set.of(retina.id()))));
    }

    @Test
    void propagatesAnAlreadyRegisteredAuthUserFromTheRepository() {
        when(specialties.find(any(), any())).thenReturn(List.of(retina));
        doThrow(new SpecialistAlreadyRegisteredException(UUID.randomUUID())).when(specialists).create(any());

        assertThrows(SpecialistAlreadyRegisteredException.class,
                () -> handler.register(registration(Set.of(retina.id()))));
    }

    @Test
    void updatesTheProfileKeepingTheCurrentStatus() {
        Specialist inactive = TestData.specialist(UUID.randomUUID(), SpecialistStatus.INACTIVE);
        when(specialists.findById(inactive.id())).thenReturn(Optional.of(inactive));
        when(specialties.find(any(), any())).thenReturn(List.of(retina));

        Specialist updated = handler.update(new UpdateSpecialistCommand(admin, inactive.id(), "New Name", "msp-2", null,
                Set.of(retina.id()), null, "token"));

        assertEquals(SpecialistStatus.INACTIVE, updated.status());
        assertEquals("New Name", updated.fullName());
        verify(specialists).update(updated);
        verify(cache).evictSpecialist(updated.id());
        verify(events).publishSpecialtiesChanged(any());
        verify(events, never()).publishStatusChanged(any());
    }

    @Test
    void aDeactivatedOphthalmologistCannotUpdateTheirOwnProfile() {
        UUID ownerId = UUID.randomUUID();
        Specialist inactive = TestData.specialist(ownerId, SpecialistStatus.INACTIVE);
        when(specialists.findById(inactive.id())).thenReturn(Optional.of(inactive));

        assertThrows(ProfileAccessDeniedException.class, () -> handler.update(new UpdateSpecialistCommand(
                new Caller(ownerId, CallerRole.OPHTHALMOLOGIST), inactive.id(), "New Name", "msp-2", null,
                Set.of(retina.id()), null, "token")));

        verify(specialists, never()).update(any());
        verifyNoInteractions(events, cache, notifier);
    }

    @Test
    void anOphthalmologistRegistersTheirOwnProfileFromTheirAccountWithoutSendingAnId() {
        when(specialties.find(any(), any())).thenReturn(List.of(retina));
        Caller ophthalmologist = new Caller(UUID.randomUUID(), CallerRole.OPHTHALMOLOGIST);

        Specialist created = handler.register(registrationBy(ophthalmologist, null));

        assertEquals(ophthalmologist.userId(), created.authUserId());
        verify(specialists).create(created);
    }

    @Test
    void anOphthalmologistMaySendTheirOwnAccountId() {
        when(specialties.find(any(), any())).thenReturn(List.of(retina));
        Caller ophthalmologist = new Caller(UUID.randomUUID(), CallerRole.OPHTHALMOLOGIST);

        Specialist created = handler.register(registrationBy(ophthalmologist, ophthalmologist.userId()));

        assertEquals(ophthalmologist.userId(), created.authUserId());
    }

    @Test
    void anOphthalmologistCannotRegisterAProfileForAnotherAccount() {
        Caller ophthalmologist = new Caller(UUID.randomUUID(), CallerRole.OPHTHALMOLOGIST);

        assertThrows(ProfileAccessDeniedException.class,
                () -> handler.register(registrationBy(ophthalmologist, UUID.randomUUID())));

        verifyNoInteractions(specialists);
    }

    @Test
    void anAdministratorMustNameTheAccountOfTheProfile() {
        assertThrows(InvalidSpecialistException.class, () -> handler.register(registrationBy(admin, null)));

        verifyNoInteractions(specialists);
    }

    @Test
    void anOphthalmologistEditsTheirOwnProfile() {
        UUID ownerUserId = UUID.randomUUID();
        Specialist own = TestData.specialist(ownerUserId, SpecialistStatus.ACTIVE);
        when(specialists.findById(own.id())).thenReturn(Optional.of(own));
        when(specialties.find(any(), any())).thenReturn(List.of(retina));

        Specialist updated = handler.update(new UpdateSpecialistCommand(
                new Caller(ownerUserId, CallerRole.OPHTHALMOLOGIST), own.id(), "New Name", "msp-2", null,
                Set.of(retina.id()), null, "token"));

        assertEquals("New Name", updated.fullName());
        verify(specialists).update(updated);
    }

    @Test
    void anOphthalmologistCannotEditAnotherProfileAndNothingIsPersisted() {
        Specialist someoneElse = TestData.specialist(UUID.randomUUID(), SpecialistStatus.ACTIVE);
        when(specialists.findById(someoneElse.id())).thenReturn(Optional.of(someoneElse));

        assertThrows(ProfileAccessDeniedException.class, () -> handler.update(new UpdateSpecialistCommand(
                new Caller(UUID.randomUUID(), CallerRole.OPHTHALMOLOGIST), someoneElse.id(), "New Name", "msp-2",
                null, Set.of(retina.id()), null, "token")));

        verify(specialists, never()).update(any());
        verifyNoInteractions(events, cache);
    }

    @Test
    void failsToUpdateAMissingSpecialist() {
        UUID missing = UUID.randomUUID();
        when(specialists.findById(missing)).thenReturn(Optional.empty());

        assertThrows(SpecialistNotFoundException.class, () -> handler.update(new UpdateSpecialistCommand(admin, missing,
                "Name", "msp-2", null, Set.of(retina.id()), null, "token")));
    }

    private UpdateSpecialistCommand selection(Specialist specialist, Set<UUID> serviceIds) {
        return new UpdateSpecialistCommand(admin, specialist.id(), specialist.fullName(),
                specialist.professionalLicenseNumber(), null, Set.of(retina.id()), serviceIds, "token");
    }

    private static OfferedService offeredService(UUID id) {
        return new OfferedService(id, "CODE", "Service", 30);
    }

    @Test
    void selectingServicesStoresThemAndAnnouncesTheCompatibilityChange() {
        Specialist current = TestData.activeSpecialist();
        UUID service = UUID.randomUUID();
        when(specialists.findById(current.id())).thenReturn(Optional.of(current));
        when(specialties.find(any(), any())).thenReturn(specialtiesOf(current));
        when(offered.find(any(), any())).thenReturn(List.of(offeredService(service)));

        Specialist updated = handler.update(new UpdateSpecialistCommand(admin, current.id(), current.fullName(),
                current.professionalLicenseNumber(), null, Set.of(current.specialtyIds().get(0)),
                Set.of(service), "token"));

        assertEquals(Set.of(service), updated.serviceIds());
        verify(events).publishSpecialtiesChanged(any());
        verify(cache).evictSpecialist(current.id());
    }

    @Test
    void aServiceTheSpecialtiesDoNotCoverIsRejected() {
        Specialist current = TestData.activeSpecialist();
        when(specialists.findById(current.id())).thenReturn(Optional.of(current));
        when(specialties.find(any(), any())).thenReturn(List.of(retina));
        when(offered.find(any(), any())).thenReturn(List.of());

        assertThrows(InvalidSpecialistException.class,
                () -> handler.update(selection(current, Set.of(UUID.randomUUID()))));

        verify(specialists, never()).update(any());
    }

    @Test
    void anOmittedSelectionIsKeptAndTheCatalogIsNotAsked() {
        UUID service = UUID.randomUUID();
        Specialist current = TestData.activeSpecialist().withServices(Set.of(service));
        when(specialists.findById(current.id())).thenReturn(Optional.of(current));
        when(specialties.find(any(), any())).thenReturn(specialtiesOf(current));

        Specialist updated = handler.update(new UpdateSpecialistCommand(admin, current.id(), "New Name",
                current.professionalLicenseNumber(), null, Set.of(current.specialtyIds().get(0)), null, "token"));

        assertEquals(Set.of(service), updated.serviceIds());
        verifyNoInteractions(offered, events);
    }

    @Test
    void changingTheSpecialtiesDropsTheSelectedServicesTheyNoLongerCover() {
        UUID kept = UUID.randomUUID();
        UUID dropped = UUID.randomUUID();
        Specialist current = TestData.activeSpecialist().withServices(Set.of(kept, dropped));
        when(specialists.findById(current.id())).thenReturn(Optional.of(current));
        when(specialties.find(any(), any())).thenReturn(List.of(retina));
        when(offered.find(any(), any())).thenReturn(List.of(offeredService(kept)));

        assertEquals(Set.of(kept), handler.update(selection(current, null)).serviceIds());
        verify(scheduleEvents).publishServicesChanged(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void deactivatingPersistsEvictsTheCacheAndPublishesTheEvent() {
        Specialist active = TestData.activeSpecialist();
        when(specialists.findById(active.id())).thenReturn(Optional.of(active));

        Specialist inactive = handler.changeStatus(
                new ChangeSpecialistStatusCommand(active.id(), SpecialistStatus.INACTIVE));

        assertEquals(SpecialistStatus.INACTIVE, inactive.status());
        verify(specialists).update(inactive);
        verify(cache).evictSpecialist(active.id());
        ArgumentCaptor<SpecialistStatusChangedEvent> event =
                ArgumentCaptor.forClass(SpecialistStatusChangedEvent.class);
        verify(events).publishStatusChanged(event.capture());
        assertEquals(active.id(), event.getValue().specialistId());
        assertEquals(SpecialistStatus.INACTIVE, event.getValue().status());
    }

    @Test
    void repeatingTheCurrentStatusHasNoSideEffects() {
        Specialist active = TestData.activeSpecialist();
        when(specialists.findById(active.id())).thenReturn(Optional.of(active));

        assertSame(active, handler.changeStatus(new ChangeSpecialistStatusCommand(active.id(),
                SpecialistStatus.ACTIVE)));

        verify(specialists, never()).update(any());
        verifyNoInteractions(cache, events);
    }

    @Test
    void failsToChangeTheStatusOfAMissingSpecialist() {
        UUID missing = UUID.randomUUID();
        when(specialists.findById(missing)).thenReturn(Optional.empty());

        assertThrows(SpecialistNotFoundException.class, () -> handler.changeStatus(
                new ChangeSpecialistStatusCommand(missing, SpecialistStatus.INACTIVE)));
        verifyNoInteractions(cache, events);
    }

    private static List<Specialty> specialtiesOf(Specialist specialist) {
        return specialist.specialtyIds().stream().map(id -> new Specialty(id, "Specialty", true)).toList();
    }

    private static org.foraf.medp.application.port.ClinicHoursRepository clinicHours() {
        var repository = mock(org.foraf.medp.application.port.ClinicHoursRepository.class);
        org.mockito.Mockito.when(repository.current()).thenReturn(org.foraf.medp.domain.ClinicHours.DEFAULT);
        return repository;
    }
}
