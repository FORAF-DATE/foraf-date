package org.foraf.srvc.unit;

import static org.foraf.srvc.unit.TestData.GLAUCOMA;
import static org.foraf.srvc.unit.TestData.RETINA;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.foraf.srvc.application.command.ServiceCommandHandler;
import org.foraf.srvc.domain.exception.ServiceNotFoundException;
import org.foraf.srvc.domain.model.OphthalmicService;
import org.foraf.srvc.domain.model.ServiceChangeEvent;
import org.foraf.srvc.domain.model.ServiceChangeType;
import org.foraf.srvc.domain.port.in.ChangeServiceStatusCommand;
import org.foraf.srvc.domain.port.out.ServiceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

class ServiceCommandHandlerUnitTest {

    private ServiceRepository services;
    private ApplicationEventPublisher events;
    private ServiceCommandHandler handler;

    @BeforeEach
    void setUp() {
        services = mock(ServiceRepository.class);
        events = mock(ApplicationEventPublisher.class);
        handler = new ServiceCommandHandler(services, events);
    }

    private OphthalmicService stored() {
        OphthalmicService current = TestData.service(RETINA, Set.of(GLAUCOMA), true);
        when(services.findById(current.id())).thenReturn(Optional.of(current));
        return current;
    }

    @Test
    void changingToTheCurrentStatusIsANoOp() {
        OphthalmicService current = stored();

        assertSame(current, handler.changeStatus(new ChangeServiceStatusCommand(current.id(), true)));

        verify(services, never()).updateStatus(any(), anyBoolean(), any());
        verifyNoInteractions(events);
    }

    @Test
    void deactivatingAndActivatingAreStoredAndPublished() {
        OphthalmicService current = stored();

        OphthalmicService off = handler.changeStatus(new ChangeServiceStatusCommand(current.id(), false));

        assertFalse(off.active());
        verify(services).updateStatus(current.id(), false, off.updatedAt());
        ArgumentCaptor<ServiceChangeEvent> event = ArgumentCaptor.forClass(ServiceChangeEvent.class);
        verify(events).publishEvent(event.capture());
        assertEquals(ServiceChangeType.STATUS_CHANGED, event.getValue().type());

        OphthalmicService inactive = TestData.service(RETINA, Set.of(), false);
        when(services.findById(inactive.id())).thenReturn(Optional.of(inactive));
        assertTrue(handler.changeStatus(new ChangeServiceStatusCommand(inactive.id(), true)).active());
    }

    @Test
    void changingTheStatusOfAMissingServiceFails() {
        UUID id = UUID.randomUUID();
        when(services.findById(id)).thenReturn(Optional.empty());

        assertThrows(ServiceNotFoundException.class,
                () -> handler.changeStatus(new ChangeServiceStatusCommand(id, false)));
    }
}
