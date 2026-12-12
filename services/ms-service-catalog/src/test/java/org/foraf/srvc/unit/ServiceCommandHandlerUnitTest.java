package org.foraf.srvc.unit;

import static org.foraf.srvc.unit.TestData.CORNEA;
import static org.foraf.srvc.unit.TestData.GLAUCOMA;
import static org.foraf.srvc.unit.TestData.RETINA;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.foraf.srvc.application.command.ServiceCommandHandler;
import org.foraf.srvc.domain.exception.DuplicateServiceException;
import org.foraf.srvc.domain.exception.InvalidServiceException;
import org.foraf.srvc.domain.exception.ServiceNotFoundException;
import org.foraf.srvc.domain.exception.SpecialtyNotFoundException;
import org.foraf.srvc.domain.model.AuditAction;
import org.foraf.srvc.domain.model.OphthalmicService;
import org.foraf.srvc.domain.model.ServiceAuditEntry;
import org.foraf.srvc.domain.model.ServiceChangeEvent;
import org.foraf.srvc.domain.model.ServiceChangeType;
import org.foraf.srvc.domain.port.in.ChangeServiceStatusCommand;
import org.foraf.srvc.domain.port.in.CreateServiceCommand;
import org.foraf.srvc.domain.port.in.UpdateServiceCommand;
import org.foraf.srvc.domain.port.out.ServiceAuditRepository;
import org.foraf.srvc.domain.port.out.ServiceRepository;
import org.foraf.srvc.domain.port.out.SpecialtyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

class ServiceCommandHandlerUnitTest {

    private ServiceRepository services;
    private SpecialtyRepository specialties;
    private ServiceAuditRepository audit;
    private ApplicationEventPublisher events;
    private ServiceCommandHandler handler;

    @BeforeEach
    void setUp() {
        services = mock(ServiceRepository.class);
        specialties = mock(SpecialtyRepository.class);
        audit = mock(ServiceAuditRepository.class);
        events = mock(ApplicationEventPublisher.class);
        handler = new ServiceCommandHandler(services, specialties, audit, events);
        activeSpecialties(RETINA, GLAUCOMA, CORNEA);
    }

    private void activeSpecialties(UUID... ids) {
        for (UUID id : ids) {
            when(specialties.findById(id)).thenReturn(Optional.of(TestData.specialty(id, true)));
        }
    }

    private CreateServiceCommand create(UUID specialtyId, Set<UUID> compatible, BigDecimal price, int duration) {
        return new CreateServiceCommand(specialtyId, compatible, "oct", "OCT", "d", duration, price, true, "admin-1");
    }

    private UpdateServiceCommand update(OphthalmicService current, Set<UUID> compatible, BigDecimal price) {
        return new UpdateServiceCommand(current.id(), current.specialtyId(), compatible, current.code(), current.name(),
                current.description(), current.durationMinutes(), price, current.requiresPreparation(), "admin-2");
    }

    private OphthalmicService stored() {
        OphthalmicService current = TestData.service(RETINA, Set.of(GLAUCOMA), true);
        when(services.findById(current.id())).thenReturn(Optional.of(current));
        return current;
    }

    @Test
    void createsAServiceAndRecordsTheAuditEntryAndTheEvent() {
        OphthalmicService created = handler.create(create(RETINA, Set.of(GLAUCOMA, RETINA), new BigDecimal("12"), 20));

        assertEquals("OCT", created.code());
        assertEquals(Set.of(GLAUCOMA), created.compatibleSpecialtyIds());
        assertTrue(created.active());
        verify(services).create(created);
        ArgumentCaptor<ServiceAuditEntry> entry = ArgumentCaptor.forClass(ServiceAuditEntry.class);
        verify(audit).record(entry.capture());
        assertEquals(AuditAction.CREATED, entry.getValue().action());
        assertEquals("admin-1", entry.getValue().performedBy());
        ArgumentCaptor<ServiceChangeEvent> event = ArgumentCaptor.forClass(ServiceChangeEvent.class);
        verify(events).publishEvent(event.capture());
        assertEquals(ServiceChangeType.CREATED, event.getValue().type());
        assertSame(created, event.getValue().service());
    }

    @Test
    void rejectsInvalidDataBeforeTouchingAnyPort() {
        assertThrows(InvalidServiceException.class, () -> handler.create(create(RETINA, null, new BigDecimal("-1"), 20)));
        assertThrows(InvalidServiceException.class, () -> handler.create(create(RETINA, null, BigDecimal.ONE, 0)));

        verifyNoInteractions(services, audit, events);
    }

    @Test
    void rejectsAnUnknownPrimarySpecialty() {
        UUID unknown = UUID.randomUUID();
        when(specialties.findById(unknown)).thenReturn(Optional.empty());

        assertThrows(SpecialtyNotFoundException.class, () -> handler.create(create(unknown, null, BigDecimal.ONE, 10)));

        verify(services, never()).create(any());
        verifyNoInteractions(audit, events);
    }

    @Test
    void rejectsAnInactivePrimarySpecialty() {
        UUID inactive = UUID.randomUUID();
        when(specialties.findById(inactive)).thenReturn(Optional.of(TestData.specialty(inactive, false)));

        assertThrows(SpecialtyNotFoundException.class, () -> handler.create(create(inactive, null, BigDecimal.ONE, 10)));
    }

    @Test
    void rejectsAnUnknownOrInactiveCompatibleSpecialty() {
        UUID unknown = UUID.randomUUID();
        UUID inactive = UUID.randomUUID();
        when(specialties.findById(unknown)).thenReturn(Optional.empty());
        when(specialties.findById(inactive)).thenReturn(Optional.of(TestData.specialty(inactive, false)));

        assertThrows(SpecialtyNotFoundException.class,
                () -> handler.create(create(RETINA, Set.of(unknown), BigDecimal.ONE, 10)));
        assertThrows(SpecialtyNotFoundException.class,
                () -> handler.create(create(RETINA, Set.of(inactive), BigDecimal.ONE, 10)));

        verify(services, never()).create(any());
    }

    @Test
    void rejectsADuplicateCode() {
        when(services.existsByCode(anyString(), any())).thenReturn(true);

        DuplicateServiceException ex = assertThrows(DuplicateServiceException.class,
                () -> handler.create(create(RETINA, null, BigDecimal.ONE, 10)));

        assertTrue(ex.getMessage().contains("code"));
        verify(services, never()).create(any());
        verifyNoInteractions(audit, events);
    }

    @Test
    void rejectsADuplicateName() {
        when(services.existsByName(anyString(), any())).thenReturn(true);

        DuplicateServiceException ex = assertThrows(DuplicateServiceException.class,
                () -> handler.create(create(RETINA, null, BigDecimal.ONE, 10)));

        assertTrue(ex.getMessage().contains("name"));
        verify(services, never()).create(any());
    }

    @Test
    void updatingAMissingServiceFails() {
        UUID id = UUID.randomUUID();
        when(services.findById(id)).thenReturn(Optional.empty());

        assertThrows(ServiceNotFoundException.class, () -> handler.update(
                new UpdateServiceCommand(id, RETINA, null, "C", "N", null, 10, BigDecimal.ONE, false, "a")));

        verify(services, never()).update(any());
    }

    @Test
    void anUpdateThatChangesNothingWritesNothing() {
        OphthalmicService current = stored();

        OphthalmicService result = handler.update(update(current, current.compatibleSpecialtyIds(), current.price()));

        assertSame(current, result);
        verify(services, never()).update(any());
        verifyNoInteractions(audit, events);
    }

    @Test
    void aPriceChangeIsAuditedAndPublished() {
        OphthalmicService current = stored();

        OphthalmicService result = handler.update(update(current, null, new BigDecimal("99.90")));

        assertEquals(new BigDecimal("99.90"), result.price());
        verify(services).update(result);
        ArgumentCaptor<ServiceAuditEntry> entry = ArgumentCaptor.forClass(ServiceAuditEntry.class);
        verify(audit).record(entry.capture());
        assertEquals(AuditAction.PRICE_CHANGED, entry.getValue().action());
        assertEquals("admin-2", entry.getValue().performedBy());
        ArgumentCaptor<ServiceChangeEvent> event = ArgumentCaptor.forClass(ServiceChangeEvent.class);
        verify(events).publishEvent(event.capture());
        assertEquals(ServiceChangeType.UPDATED, event.getValue().type());
    }

    @Test
    void aPriceAndDetailsChangeWritesBothAuditEntries() {
        OphthalmicService current = stored();

        handler.update(new UpdateServiceCommand(current.id(), current.specialtyId(), null, current.code(), "Renamed",
                current.description(), current.durationMinutes(), new BigDecimal("10"), current.requiresPreparation(),
                "admin-2"));

        ArgumentCaptor<ServiceAuditEntry> entries = ArgumentCaptor.forClass(ServiceAuditEntry.class);
        verify(audit, times(2)).record(entries.capture());
        assertEquals(List.of(AuditAction.UPDATED, AuditAction.PRICE_CHANGED),
                entries.getAllValues().stream().map(ServiceAuditEntry::action).toList());
        verify(events, times(1)).publishEvent(any(ServiceChangeEvent.class));
    }

    @Test
    void omittingTheCompatibleSetKeepsTheCurrentOne() {
        OphthalmicService current = stored();

        OphthalmicService result = handler.update(update(current, null, new BigDecimal("1")));

        assertEquals(current.compatibleSpecialtyIds(), result.compatibleSpecialtyIds());
    }

    @Test
    void anEmptyCompatibleSetClearsThem() {
        OphthalmicService current = stored();

        OphthalmicService result = handler.update(update(current, Set.of(), current.price()));

        assertTrue(result.compatibleSpecialtyIds().isEmpty());
        ArgumentCaptor<ServiceAuditEntry> entry = ArgumentCaptor.forClass(ServiceAuditEntry.class);
        verify(audit).record(entry.capture());
        assertEquals(AuditAction.UPDATED, entry.getValue().action());
    }

    @Test
    void onlyNewlyAddedCompatibleSpecialtiesAreValidated() {
        OphthalmicService current = stored();
        when(specialties.findById(GLAUCOMA)).thenReturn(Optional.of(TestData.specialty(GLAUCOMA, false)));

        handler.update(update(current, Set.of(GLAUCOMA, CORNEA), current.price()));

        verify(specialties).findById(CORNEA);
        verify(specialties, never()).findById(GLAUCOMA);
        verify(services).update(any());
    }

    @Test
    void anAddedInactiveCompatibleSpecialtyIsRejected() {
        OphthalmicService current = stored();
        UUID inactive = UUID.randomUUID();
        when(specialties.findById(inactive)).thenReturn(Optional.of(TestData.specialty(inactive, false)));

        assertThrows(SpecialtyNotFoundException.class,
                () -> handler.update(update(current, Set.of(GLAUCOMA, inactive), current.price())));

        verify(services, never()).update(any());
    }

    @Test
    void changingThePrimarySpecialtyValidatesTheNewOne() {
        OphthalmicService current = stored();
        UUID unknown = UUID.randomUUID();
        when(specialties.findById(unknown)).thenReturn(Optional.empty());

        assertThrows(SpecialtyNotFoundException.class, () -> handler.update(new UpdateServiceCommand(current.id(), unknown,
                null, current.code(), current.name(), current.description(), current.durationMinutes(), current.price(),
                current.requiresPreparation(), "a")));
    }

    @Test
    void anUpdateIntoAnExistingCodeOrNameIsRejectedExcludingTheServiceItself() {
        OphthalmicService current = stored();
        when(services.existsByName("Renamed", current.id())).thenReturn(true);

        assertThrows(DuplicateServiceException.class, () -> handler.update(new UpdateServiceCommand(current.id(),
                current.specialtyId(), null, current.code(), "Renamed", null, 30, current.price(), true, "a")));

        verify(services).existsByCode(current.code(), current.id());
        verify(services, never()).update(any());
    }

    @Test
    void changingToTheCurrentStatusIsANoOp() {
        OphthalmicService current = stored();

        assertSame(current, handler.changeStatus(new ChangeServiceStatusCommand(current.id(), true, "a")));

        verify(services, never()).update(any());
        verifyNoInteractions(audit, events);
    }

    @Test
    void deactivatingAndActivatingAreAuditedAndPublished() {
        OphthalmicService current = stored();

        OphthalmicService off = handler.changeStatus(new ChangeServiceStatusCommand(current.id(), false, "admin-3"));

        assertFalse(off.active());
        ArgumentCaptor<ServiceAuditEntry> entry = ArgumentCaptor.forClass(ServiceAuditEntry.class);
        verify(audit).record(entry.capture());
        assertEquals(AuditAction.DEACTIVATED, entry.getValue().action());
        ArgumentCaptor<ServiceChangeEvent> event = ArgumentCaptor.forClass(ServiceChangeEvent.class);
        verify(events).publishEvent(event.capture());
        assertEquals(ServiceChangeType.STATUS_CHANGED, event.getValue().type());

        OphthalmicService inactive = TestData.service(RETINA, Set.of(), false);
        when(services.findById(inactive.id())).thenReturn(Optional.of(inactive));
        assertTrue(handler.changeStatus(new ChangeServiceStatusCommand(inactive.id(), true, "a")).active());
    }

    @Test
    void changingTheStatusOfAMissingServiceFails() {
        UUID id = UUID.randomUUID();
        when(services.findById(id)).thenReturn(Optional.empty());

        assertThrows(ServiceNotFoundException.class,
                () -> handler.changeStatus(new ChangeServiceStatusCommand(id, false, "a")));
    }
}
