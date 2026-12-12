package org.foraf.medp.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.foraf.medp.application.port.SpecialistRepository;
import org.foraf.medp.application.usecase.ListSpecialistsQuery;
import org.foraf.medp.application.usecase.SpecialistQueryHandler;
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

    @Test
    void returnsAnActiveSpecialistToAnyone() {
        Specialist active = TestData.activeSpecialist();
        when(specialists.findById(active.id())).thenReturn(Optional.of(active));

        assertSame(active, handler.get(active.id(), true));
        assertSame(active, handler.get(active.id(), false));
    }

    @Test
    void hidesAnInactiveSpecialistWhenOnlyActiveOnesAreAllowed() {
        Specialist inactive = TestData.specialist(UUID.randomUUID(), SpecialistStatus.INACTIVE);
        when(specialists.findById(inactive.id())).thenReturn(Optional.of(inactive));

        assertThrows(SpecialistNotFoundException.class, () -> handler.get(inactive.id(), true));
    }

    @Test
    void showsAnInactiveSpecialistToStaff() {
        Specialist inactive = TestData.specialist(UUID.randomUUID(), SpecialistStatus.INACTIVE);
        when(specialists.findById(inactive.id())).thenReturn(Optional.of(inactive));

        assertSame(inactive, handler.get(inactive.id(), false));
    }

    @Test
    void reportsAMissingSpecialistAsNotFound() {
        UUID missing = UUID.randomUUID();
        when(specialists.findById(missing)).thenReturn(Optional.empty());

        assertThrows(SpecialistNotFoundException.class, () -> handler.get(missing, false));
    }

    @Test
    void listsWithTheRequestedFilters() {
        UUID specialtyId = UUID.randomUUID();
        List<Specialist> found = List.of(TestData.activeSpecialist());
        when(specialists.search(specialtyId, SpecialistStatus.ACTIVE)).thenReturn(found);

        assertEquals(found, handler.list(new ListSpecialistsQuery(specialtyId, SpecialistStatus.ACTIVE)));
        verify(specialists).search(specialtyId, SpecialistStatus.ACTIVE);
    }
}
