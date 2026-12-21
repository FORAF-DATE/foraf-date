package org.foraf.srvc.unit;

import static org.foraf.srvc.unit.TestData.RETINA;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.foraf.srvc.domain.exception.ServiceNotFoundException;
import java.util.Set;
import org.foraf.srvc.application.query.ServiceQueryHandler;
import org.foraf.srvc.domain.model.OphthalmicService;
import org.foraf.srvc.domain.model.Specialty;
import org.foraf.srvc.domain.port.out.ServiceRepository;
import org.foraf.srvc.domain.port.out.SpecialtyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ServiceQueryHandlerUnitTest {

    private ServiceRepository services;
    private SpecialtyRepository specialties;
    private ServiceQueryHandler handler;

    @BeforeEach
    void setUp() {
        services = mock(ServiceRepository.class);
        specialties = mock(SpecialtyRepository.class);
        handler = new ServiceQueryHandler(services, specialties);
    }

    @Test
    void returnsAnActiveServiceToAnyCaller() {
        OphthalmicService active = TestData.service();
        when(services.findById(active.id())).thenReturn(Optional.of(active));

        assertSame(active, handler.getService(active.id(), false));
        assertSame(active, handler.getService(active.id(), true));
    }

    @Test
    void hidesAnInactiveServiceUnlessInactiveOnesAreRequested() {
        OphthalmicService inactive = TestData.service(RETINA, Set.of(), false);
        when(services.findById(inactive.id())).thenReturn(Optional.of(inactive));

        assertThrows(ServiceNotFoundException.class, () -> handler.getService(inactive.id(), false));
        assertSame(inactive, handler.getService(inactive.id(), true));
    }

    @Test
    void anUnknownServiceIsNotFound() {
        UUID id = UUID.randomUUID();
        when(services.findById(id)).thenReturn(Optional.empty());

        assertThrows(ServiceNotFoundException.class, () -> handler.getService(id, true));
    }

    @Test
    void listsServicesHonouringTheInactiveFlag() {
        List<OphthalmicService> activeOnly = List.of(TestData.service());
        List<OphthalmicService> all = List.of(TestData.service(), TestData.service(RETINA, Set.of(), false));
        when(services.findAll(false)).thenReturn(activeOnly);
        when(services.findAll(true)).thenReturn(all);

        assertEquals(activeOnly, handler.listServices(false));
        assertEquals(all, handler.listServices(true));
    }

    @Test
    void listsSpecialtiesHonouringTheInactiveFlag() {
        List<Specialty> active = List.of(TestData.specialty(RETINA, true));
        when(specialties.findAll(false)).thenReturn(active);

        assertEquals(active, handler.listSpecialties(false));
        handler.listSpecialties(true);
        verify(specialties).findAll(true);
    }
}
