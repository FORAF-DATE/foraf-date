package org.foraf.srvc.unit;

import static org.foraf.srvc.unit.TestData.CORNEA;
import static org.foraf.srvc.unit.TestData.GLAUCOMA;
import static org.foraf.srvc.unit.TestData.RETINA;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import org.foraf.srvc.application.query.CompatibilityQueryHandler;
import org.foraf.srvc.domain.exception.SpecialistAccessDeniedException;
import org.foraf.srvc.domain.exception.SpecialistDirectoryUnavailableException;
import org.foraf.srvc.domain.model.CompatibilityResult;
import org.foraf.srvc.domain.model.OphthalmicService;
import org.foraf.srvc.domain.model.RejectionReason;
import org.foraf.srvc.domain.model.SpecialistSummary;
import org.foraf.srvc.domain.port.out.ServiceRepository;
import org.foraf.srvc.domain.port.out.SpecialistDirectory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CompatibilityQueryHandlerUnitTest {

    private ServiceRepository services;
    private SpecialistDirectory directory;
    private CompatibilityQueryHandler handler;

    @BeforeEach
    void setUp() {
        services = mock(ServiceRepository.class);
        directory = mock(SpecialistDirectory.class);
        handler = new CompatibilityQueryHandler(services, directory);
    }

    private CompatibilityResult validate(UUID serviceId, UUID specialistId) throws Exception {
        return handler.validate(serviceId, specialistId, "token").toCompletableFuture().get();
    }

    private void specialistIs(SpecialistSummary specialist) {
        when(directory.findSpecialist(specialist.id(), "token"))
                .thenReturn(CompletableFuture.completedFuture(Optional.of(specialist)));
    }

    @Test
    void aCompatibleActiveSpecialistIsValid() throws Exception {
        OphthalmicService service = TestData.service();
        when(services.findById(service.id())).thenReturn(Optional.of(service));
        SpecialistSummary specialist = TestData.specialist("Ana", true, GLAUCOMA);
        specialistIs(specialist);

        CompatibilityResult result = validate(service.id(), specialist.id());

        assertTrue(result.compatible());
        assertEquals(service, result.service());
    }

    @Test
    void aMissingServiceIsRejectedWithoutCallingTheDirectory() throws Exception {
        UUID id = UUID.randomUUID();
        when(services.findById(id)).thenReturn(Optional.empty());

        CompatibilityResult result = validate(id, UUID.randomUUID());

        assertEquals(RejectionReason.SERVICE_NOT_FOUND, result.reason());
        verifyNoInteractions(directory);
    }

    @Test
    void anInactiveServiceIsRejectedWithoutCallingTheDirectory() throws Exception {
        OphthalmicService inactive = TestData.service(RETINA, Set.of(), false);
        when(services.findById(inactive.id())).thenReturn(Optional.of(inactive));

        CompatibilityResult result = validate(inactive.id(), UUID.randomUUID());

        assertEquals(RejectionReason.SERVICE_INACTIVE, result.reason());
        assertEquals(inactive, result.service());
        verifyNoInteractions(directory);
    }

    @Test
    void anUnknownSpecialistIsRejected() throws Exception {
        OphthalmicService service = TestData.service();
        when(services.findById(service.id())).thenReturn(Optional.of(service));
        UUID specialistId = UUID.randomUUID();
        when(directory.findSpecialist(specialistId, "token")).thenReturn(CompletableFuture.completedFuture(Optional.empty()));

        assertEquals(RejectionReason.SPECIALIST_NOT_FOUND, validate(service.id(), specialistId).reason());
    }

    @Test
    void anInactiveSpecialistAndAMismatchAreRejected() throws Exception {
        OphthalmicService service = TestData.service();
        when(services.findById(service.id())).thenReturn(Optional.of(service));
        SpecialistSummary inactive = TestData.specialist("Ana", false, RETINA);
        SpecialistSummary wrong = TestData.specialist("Beto", true, CORNEA);
        specialistIs(inactive);
        specialistIs(wrong);

        assertEquals(RejectionReason.SPECIALIST_INACTIVE, validate(service.id(), inactive.id()).reason());
        assertEquals(RejectionReason.SPECIALTY_MISMATCH, validate(service.id(), wrong.id()).reason());
    }

    @Test
    void theCallersTokenIsRelayedToTheDirectory() throws Exception {
        OphthalmicService service = TestData.service();
        when(services.findById(service.id())).thenReturn(Optional.of(service));
        SpecialistSummary specialist = TestData.specialist("Ana", true, RETINA);
        specialistIs(specialist);

        validate(service.id(), specialist.id());

        verify(directory).findSpecialist(specialist.id(), "token");
    }

    @Test
    void anUnavailableDirectoryFailsTheValidationInsteadOfGuessing() {
        OphthalmicService service = TestData.service();
        when(services.findById(service.id())).thenReturn(Optional.of(service));
        UUID specialistId = UUID.randomUUID();
        when(directory.findSpecialist(any(), any())).thenReturn(CompletableFuture.failedFuture(
                new SpecialistDirectoryUnavailableException("down", null)));

        ExecutionException failure = assertThrows(ExecutionException.class, () -> validate(service.id(), specialistId));

        assertInstanceOf(SpecialistDirectoryUnavailableException.class, failure.getCause());
    }

    @Test
    void aRejectedTokenFailsTheValidation() {
        OphthalmicService service = TestData.service();
        when(services.findById(service.id())).thenReturn(Optional.of(service));
        when(directory.findSpecialist(any(), any())).thenReturn(CompletableFuture.failedFuture(
                new SpecialistAccessDeniedException(403)));

        ExecutionException failure = assertThrows(ExecutionException.class,
                () -> validate(service.id(), UUID.randomUUID()));

        assertInstanceOf(SpecialistAccessDeniedException.class, failure.getCause());
    }
}
