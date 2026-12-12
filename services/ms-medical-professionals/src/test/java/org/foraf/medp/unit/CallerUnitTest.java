package org.foraf.medp.unit;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.UUID;
import org.foraf.medp.domain.AgendaAccessDeniedException;
import org.foraf.medp.domain.Caller;
import org.foraf.medp.domain.CallerRole;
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
    void anOphthalmologistManagesTheirOwnAgendaEvenWhenInactive() {
        Specialist inactive = TestData.specialist(ownerUserId, SpecialistStatus.INACTIVE);

        assertDoesNotThrow(() -> new Caller(ownerUserId, CallerRole.OPHTHALMOLOGIST).requireAgendaAccess(inactive));
    }

    @Test
    void anOphthalmologistCannotManageAnotherAgenda() {
        Caller stranger = new Caller(UUID.randomUUID(), CallerRole.OPHTHALMOLOGIST);

        assertThrows(AgendaAccessDeniedException.class, () -> stranger.requireAgendaAccess(specialist));
    }

    @Test
    void aPatientCannotManageAnyAgendaNotEvenWithTheSameUserId() {
        assertThrows(AgendaAccessDeniedException.class,
                () -> new Caller(ownerUserId, CallerRole.PATIENT).requireAgendaAccess(specialist));
    }
}
