package org.foraf.srvc.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.grpc.Status;
import io.grpc.StatusException;
import io.grpc.stub.StreamObserver;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import org.foraf.srvc.domain.exception.SpecialistAccessDeniedException;
import org.foraf.srvc.domain.exception.SpecialistDirectoryUnavailableException;
import org.foraf.srvc.domain.model.CompatibilityResult;
import org.foraf.srvc.domain.model.OphthalmicService;
import org.foraf.srvc.domain.model.RejectionReason;
import org.foraf.srvc.domain.port.in.ServiceCompatibilityUseCase;
import org.foraf.srvc.domain.port.in.ServiceQueryUseCase;
import org.foraf.srvc.infrastructure.adapter.in.grpc.CatalogValidationGrpcService;
import org.foraf.srvc.infrastructure.adapter.in.grpc.proto.ValidationRequest;
import org.foraf.srvc.infrastructure.adapter.in.grpc.proto.ValidationResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/** Calls the service directly, without a gRPC server; the security layer in front of it is not part of the unit. */
class CatalogValidationGrpcServiceUnitTest {

    private ServiceCompatibilityUseCase compatibility;
    private CatalogValidationGrpcService grpc;
    @SuppressWarnings("unchecked")
    private final StreamObserver<ValidationResponse> observer = mock(StreamObserver.class);

    @BeforeEach
    void setUp() {
        compatibility = mock(ServiceCompatibilityUseCase.class);
        grpc = new CatalogValidationGrpcService(compatibility, mock(ServiceQueryUseCase.class));
        Jwt jwt = Jwt.withTokenValue("caller-token").header("alg", "none").claim("role", "PATIENT")
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    private static ValidationRequest request(String serviceId, String specialistId) {
        return ValidationRequest.newBuilder().setServiceId(serviceId).setSpecialistId(specialistId).build();
    }

    private Status.Code failureCode() {
        ArgumentCaptor<Throwable> error = ArgumentCaptor.forClass(Throwable.class);
        verify(observer).onError(error.capture());
        verify(observer, never()).onNext(any());
        return ((StatusException) error.getValue()).getStatus().getCode();
    }

    @Test
    void aCallWithoutAnAuthenticatedJwtIsUnauthenticated() {
        SecurityContextHolder.clearContext();

        grpc.validateServiceAndSpecialist(request(UUID.randomUUID().toString(), UUID.randomUUID().toString()), observer);

        assertEquals(Status.Code.UNAUTHENTICATED, failureCode());
        verifyNoInteractions(compatibility);
    }

    @Test
    void malformedIdsAreInvalidArguments() {
        grpc.validateServiceAndSpecialist(request("not-a-uuid", UUID.randomUUID().toString()), observer);
        assertEquals(Status.Code.INVALID_ARGUMENT, failureCode());

        StreamObserver<ValidationResponse> other = mock(StreamObserver.class);
        grpc.validateServiceAndSpecialist(request(UUID.randomUUID().toString(), ""), other);
        verify(other).onError(any());
        verifyNoInteractions(compatibility);
    }

    @Test
    void aValidPairIsAnsweredWithTheServiceData() {
        OphthalmicService service = TestData.service();
        UUID specialistId = UUID.randomUUID();
        when(compatibility.validate(eq(service.id()), eq(specialistId), eq("caller-token")))
                .thenReturn(CompletableFuture.completedFuture(CompatibilityResult.ok(service)));

        grpc.validateServiceAndSpecialist(request(service.id().toString(), specialistId.toString()), observer);

        ArgumentCaptor<ValidationResponse> response = ArgumentCaptor.forClass(ValidationResponse.class);
        verify(observer).onNext(response.capture());
        verify(observer).onCompleted();
        assertTrue(response.getValue().getValid());
        assertEquals(service.durationMinutes(), response.getValue().getDurationMinutes());
        assertEquals("45.50", response.getValue().getPrice());
        assertEquals(service.name(), response.getValue().getServiceName());
        assertEquals(org.foraf.srvc.infrastructure.adapter.in.grpc.proto.RejectionReason.REJECTION_REASON_UNSPECIFIED,
                response.getValue().getRejectionReason());
    }

    @Test
    void everyRejectionReasonIsMappedAndKeepsTheServiceData() {
        OphthalmicService service = TestData.service();
        for (RejectionReason reason : RejectionReason.values()) {
            StreamObserver<ValidationResponse> each = mock(StreamObserver.class);
            when(compatibility.validate(any(), any(), any())).thenReturn(CompletableFuture.completedFuture(
                    CompatibilityResult.rejected(reason, reason == RejectionReason.SERVICE_NOT_FOUND ? null : service)));

            grpc.validateServiceAndSpecialist(request(UUID.randomUUID().toString(), UUID.randomUUID().toString()), each);

            ArgumentCaptor<ValidationResponse> response = ArgumentCaptor.forClass(ValidationResponse.class);
            verify(each).onNext(response.capture());
            assertFalse(response.getValue().getValid());
            assertEquals(reason.name(), response.getValue().getRejectionReason().name());
            assertEquals(reason != RejectionReason.SERVICE_NOT_FOUND, !response.getValue().getServiceName().isEmpty());
        }
    }

    @Test
    void anUnavailableSpecialistDirectoryIsUnavailable() {
        when(compatibility.validate(any(), any(), any())).thenReturn(CompletableFuture.failedFuture(
                new CompletionException(new SpecialistDirectoryUnavailableException("down", null))));

        grpc.validateServiceAndSpecialist(request(UUID.randomUUID().toString(), UUID.randomUUID().toString()), observer);

        assertEquals(Status.Code.UNAVAILABLE, failureCode());
    }

    @Test
    void aTokenRejectedByTheDirectoryIsPermissionDenied() {
        when(compatibility.validate(any(), any(), any()))
                .thenReturn(CompletableFuture.failedFuture(new SpecialistAccessDeniedException(403)));

        grpc.validateServiceAndSpecialist(request(UUID.randomUUID().toString(), UUID.randomUUID().toString()), observer);

        assertEquals(Status.Code.PERMISSION_DENIED, failureCode());
    }

    @Test
    void anyOtherFailureIsInternal() {
        when(compatibility.validate(any(), any(), any()))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("boom")));

        grpc.validateServiceAndSpecialist(request(UUID.randomUUID().toString(), UUID.randomUUID().toString()), observer);

        assertEquals(Status.Code.INTERNAL, failureCode());
    }
}
