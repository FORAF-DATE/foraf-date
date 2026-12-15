package org.foraf.medp.unit;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.UUID;
import org.foraf.medp.domain.AgendaAccessDeniedException;
import org.foraf.medp.domain.Caller;
import org.foraf.medp.domain.CallerRole;
import org.foraf.medp.domain.InvalidSpecialistException;
import org.foraf.medp.domain.ProfileAccessDeniedException;
import org.foraf.medp.domain.Specialist;
import org.foraf.medp.domain.SpecialistStatus;
import org.junit.jupiter.api.Test;

class CallerUnitTest {

    private final UUID ownerUserId = UUID.randomUUID();
    private final Specialist specialist = TestData.specialist(ownerUserId, SpecialistStatus.ACTIVE);

    @Test
    void anAdminManagesAnyAgenda() {
        assertDoesNotThrow(() -> new Caller(UUID.randomUUID(), CallerRole.ADMIN).requireAgendaAccess(specialist));
    }

    @Test
    void anOphthalmologistManagesTheirOwnAgenda() {
        assertDoesNotThrow(() -> new Caller(ownerUserId, CallerRole.OPHTHALMOLOGIST)
                .requireAgendaAccess(specialist));
    }

    @Test
    void anOphthalmologistReadsTheirOwnAgendaEvenWhenInactive() {
        Specialist inactive = TestData.specialist(ownerUserId, SpecialistStatus.INACTIVE);

        assertDoesNotThrow(() -> new Caller(ownerUserId, CallerRole.OPHTHALMOLOGIST).requireAgendaAccess(inactive));
    }

    @Test
    void anOphthalmologistCannotChangeTheirAgendaOrProfileWhenInactive() {
        Specialist inactive = TestData.specialist(ownerUserId, SpecialistStatus.INACTIVE);
        Caller owner = new Caller(ownerUserId, CallerRole.OPHTHALMOLOGIST);

        assertThrows(AgendaAccessDeniedException.class, () -> owner.requireAgendaChange(inactive));
        assertThrows(ProfileAccessDeniedException.class, () -> owner.requireProfileAccess(inactive));
    }

    @Test
    void anOphthalmologistChangesTheirAgendaAndProfileWhenActive() {
        Caller owner = new Caller(ownerUserId, CallerRole.OPHTHALMOLOGIST);

        assertDoesNotThrow(() -> owner.requireAgendaChange(specialist));
        assertDoesNotThrow(() -> owner.requireProfileAccess(specialist));
    }

    @Test
    void anAdminChangesTheAgendaAndProfileOfAnInactiveSpecialist() {
        Specialist inactive = TestData.specialist(ownerUserId, SpecialistStatus.INACTIVE);
        Caller admin = new Caller(UUID.randomUUID(), CallerRole.ADMIN);

        assertDoesNotThrow(() -> admin.requireAgendaChange(inactive));
        assertDoesNotThrow(() -> admin.requireProfileAccess(inactive));
    }

    @Test
    void anOphthalmologistCannotManageAnotherAgenda() {
        Caller stranger = new Caller(UUID.randomUUID(), CallerRole.OPHTHALMOLOGIST);

        assertThrows(AgendaAccessDeniedException.class, () -> stranger.requireAgendaAccess(specialist));
    }

    @Test
    void anAdminEditsAnyProfile() {
        assertDoesNotThrow(() -> new Caller(UUID.randomUUID(), CallerRole.ADMIN).requireProfileAccess(specialist));
    }

    @Test
    void anOphthalmologistEditsOnlyTheirOwnProfile() {
        assertDoesNotThrow(() -> new Caller(ownerUserId, CallerRole.OPHTHALMOLOGIST).requireProfileAccess(specialist));
        assertThrows(ProfileAccessDeniedException.class,
                () -> new Caller(UUID.randomUUID(), CallerRole.OPHTHALMOLOGIST).requireProfileAccess(specialist));
    }

    @Test
    void aPatientCannotEditAProfileNotEvenWithTheSameUserId() {
        assertThrows(ProfileAccessDeniedException.class,
                () -> new Caller(ownerUserId, CallerRole.PATIENT).requireProfileAccess(specialist));
    }

    @Test
    void anAdminRegistersTheNamedAccountAndMustNameOne() {
        UUID account = UUID.randomUUID();
        Caller admin = new Caller(UUID.randomUUID(), CallerRole.ADMIN);

        assertEquals(account, admin.resolveProfileOwner(account));
        assertThrows(InvalidSpecialistException.class, () -> admin.resolveProfileOwner(null));
    }

    @Test
    void anOphthalmologistOwnsOnlyTheProfileOfTheirAccount() {
        Caller ophthalmologist = new Caller(ownerUserId, CallerRole.OPHTHALMOLOGIST);

        assertEquals(ownerUserId, ophthalmologist.resolveProfileOwner(null));
        assertEquals(ownerUserId, ophthalmologist.resolveProfileOwner(ownerUserId));
        assertThrows(ProfileAccessDeniedException.class, () -> ophthalmologist.resolveProfileOwner(UUID.randomUUID()));
    }

    @Test
    void aPatientCannotOwnAProfile() {
        assertThrows(ProfileAccessDeniedException.class,
                () -> new Caller(ownerUserId, CallerRole.PATIENT).resolveProfileOwner(null));
    }

    @Test
    void aPatientCannotManageAnyAgendaNotEvenWithTheSameUserId() {
        assertThrows(AgendaAccessDeniedException.class,
                () -> new Caller(ownerUserId, CallerRole.PATIENT).requireAgendaAccess(specialist));
    }
}
