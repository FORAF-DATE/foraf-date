package org.foraf.medp.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.foraf.medp.application.port.SpecialistRepository;
import org.foraf.medp.application.usecase.ListSpecialistsQuery;
import org.foraf.medp.application.usecase.SpecialistQueryHandler;
import org.foraf.medp.domain.Caller;
import org.foraf.medp.domain.CallerRole;
import org.foraf.medp.domain.ProfileAccessDeniedException;
import org.foraf.medp.domain.Specialist;
import org.foraf.medp.domain.SpecialistNotFoundException;
import org.foraf.medp.domain.SpecialistStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SpecialistQueryHandlerUnitTest {

    private SpecialistRepository specialists;
    private SpecialistQueryHandler handler;

    @BeforeEach
    void setUp() {
        specialists = mock(SpecialistRepository.class);
        handler = new SpecialistQueryHandler(specialists);
    }

    private static Caller caller(CallerRole role) {
        return new Caller(UUID.randomUUID(), role);
    }

    private Specialist stored(Specialist specialist) {
        when(specialists.findById(specialist.id())).thenReturn(Optional.of(specialist));
        return specialist;
    }

    @Test
    void returnsAnActiveSpecialistToAnAdminAndAPatient() {
        Specialist active = stored(TestData.activeSpecialist());

        assertSame(active, handler.get(caller(CallerRole.ADMIN), active.id()));
        assertSame(active, handler.get(caller(CallerRole.PATIENT), active.id()));
    }

    @Test
    void hidesAnInactiveSpecialistFromAPatientButNotFromAnAdmin() {
        Specialist inactive = stored(TestData.specialist(UUID.randomUUID(), SpecialistStatus.INACTIVE));

        assertThrows(SpecialistNotFoundException.class, () -> handler.get(caller(CallerRole.PATIENT), inactive.id()));
        assertSame(inactive, handler.get(caller(CallerRole.ADMIN), inactive.id()));
    }

    @Test
    void anOphthalmologistReadsTheirOwnProfileEvenWhenInactive() {
        UUID account = UUID.randomUUID();
        Specialist own = stored(TestData.specialist(account, SpecialistStatus.INACTIVE));

        assertSame(own, handler.get(new Caller(account, CallerRole.OPHTHALMOLOGIST), own.id()));
    }

    @Test
    void anOphthalmologistCannotReadAnotherSpecialist() {
        Specialist other = stored(TestData.activeSpecialist());

        assertThrows(ProfileAccessDeniedException.class,
                () -> handler.get(caller(CallerRole.OPHTHALMOLOGIST), other.id()));
    }

    @Test
    void reportsAMissingSpecialistAsNotFound() {
        UUID missing = UUID.randomUUID();
        when(specialists.findById(missing)).thenReturn(Optional.empty());

        assertThrows(SpecialistNotFoundException.class, () -> handler.get(caller(CallerRole.ADMIN), missing));
    }

    @Test
    void anOphthalmologistGetsTheProfileBoundToTheirAccount() {
        Specialist own = TestData.activeSpecialist();
        when(specialists.findByAuthUserId(own.authUserId())).thenReturn(Optional.of(own));

        assertSame(own, handler.own(new Caller(own.authUserId(), CallerRole.OPHTHALMOLOGIST)));
    }

    @Test
    void anOphthalmologistWithoutAProfileGetsNotFound() {
        Caller caller = caller(CallerRole.OPHTHALMOLOGIST);
        when(specialists.findByAuthUserId(caller.userId())).thenReturn(Optional.empty());

        assertThrows(SpecialistNotFoundException.class, () -> handler.own(caller));
    }

    @Test
    void onlyAnOphthalmologistHasAnOwnProfile() {
        assertThrows(ProfileAccessDeniedException.class, () -> handler.own(caller(CallerRole.ADMIN)));
        assertThrows(ProfileAccessDeniedException.class, () -> handler.own(caller(CallerRole.PATIENT)));
        verifyNoInteractions(specialists);
    }

    @Test
    void anAdminListsWithTheRequestedFilters() {
        UUID specialtyId = UUID.randomUUID();
        List<Specialist> found = List.of(TestData.activeSpecialist());
        when(specialists.search(specialtyId, SpecialistStatus.INACTIVE)).thenReturn(found);

        assertEquals(found, handler.list(caller(CallerRole.ADMIN),
                new ListSpecialistsQuery(specialtyId, SpecialistStatus.INACTIVE)));
    }

    @Test
    void aPatientAlwaysListsActiveSpecialistsWhateverStatusIsRequested() {
        UUID specialtyId = UUID.randomUUID();
        List<Specialist> found = List.of(TestData.activeSpecialist());
        when(specialists.search(specialtyId, SpecialistStatus.ACTIVE)).thenReturn(found);

        assertEquals(found, handler.list(caller(CallerRole.PATIENT),
                new ListSpecialistsQuery(specialtyId, SpecialistStatus.INACTIVE)));
        verify(specialists).search(specialtyId, SpecialistStatus.ACTIVE);
    }

    @Test
    void anOphthalmologistCannotListTheDirectory() {
        assertThrows(ProfileAccessDeniedException.class, () -> handler.list(caller(CallerRole.OPHTHALMOLOGIST),
                new ListSpecialistsQuery(null, null)));
        verifyNoInteractions(specialists);
    }
}
