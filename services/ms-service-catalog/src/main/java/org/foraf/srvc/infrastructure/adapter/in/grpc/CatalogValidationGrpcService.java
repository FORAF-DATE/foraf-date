package org.foraf.srvc.infrastructure.adapter.in.grpc;

import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.stream.Collectors;
import org.foraf.srvc.domain.exception.SpecialistAccessDeniedException;
import org.foraf.srvc.domain.exception.SpecialistDirectoryUnavailableException;
import org.foraf.srvc.domain.model.CompatibilityResult;
import org.foraf.srvc.domain.model.OphthalmicService;
import org.foraf.srvc.domain.port.in.PriceUseCase;
import org.foraf.srvc.domain.port.in.ServiceCompatibilityUseCase;
import org.foraf.srvc.domain.port.in.ServiceQueryUseCase;
import org.foraf.srvc.infrastructure.adapter.in.grpc.proto.CatalogValidationServiceGrpc;
import org.foraf.srvc.infrastructure.adapter.in.grpc.proto.ListSpecialtiesRequest;
import org.foraf.srvc.infrastructure.adapter.in.grpc.proto.ListSpecialtiesResponse;
import org.foraf.srvc.infrastructure.adapter.in.grpc.proto.RejectionReason;
import org.foraf.srvc.infrastructure.adapter.in.grpc.proto.ServiceSummary;
import org.foraf.srvc.infrastructure.adapter.in.grpc.proto.SpecialtySummary;
import org.foraf.srvc.infrastructure.adapter.in.grpc.proto.SpecialtyServicesRequest;
import org.foraf.srvc.infrastructure.adapter.in.grpc.proto.SpecialtyServicesResponse;
import org.foraf.srvc.infrastructure.adapter.in.grpc.proto.StandardPriceRequest;
import org.foraf.srvc.infrastructure.adapter.in.grpc.proto.StandardPriceResponse;
import org.foraf.srvc.infrastructure.adapter.in.grpc.proto.ValidationRequest;
import org.foraf.srvc.infrastructure.adapter.in.grpc.proto.ValidationResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

/**
 * Internal gRPC endpoint of the catalog. The caller's MS-Auth JWT is authenticated and role-checked by the gRPC
 * security layer, then relayed to MS-Medical-Professionals, so no service-to-service token is needed.
 */
@Service
public class CatalogValidationGrpcService extends CatalogValidationServiceGrpc.CatalogValidationServiceImplBase {

    private final ServiceCompatibilityUseCase compatibility;
    private static final String CURRENCY = "USD";

    private final ServiceQueryUseCase services;
    private final PriceUseCase prices;

    public CatalogValidationGrpcService(ServiceCompatibilityUseCase compatibility, ServiceQueryUseCase services,
                                        PriceUseCase prices) {
        this.compatibility = compatibility;
        this.services = services;
        this.prices = prices;
    }

    @Override
    public void getStandardPrice(StandardPriceRequest request, StreamObserver<StandardPriceResponse> observer) {
        observer.onNext(StandardPriceResponse.newBuilder()
                .setAmountCents(prices.current().amount().movePointRight(2).longValueExact())
                .setCurrency(CURRENCY)
                .build());
        observer.onCompleted();
    }

    @Override
    public void listServicesBySpecialties(SpecialtyServicesRequest request,
                                          StreamObserver<SpecialtyServicesResponse> observer) {
        Set<UUID> specialtyIds;
        try {
            specialtyIds = request.getSpecialtyIdsList().stream().map(UUID::fromString).collect(Collectors.toSet());
        } catch (IllegalArgumentException exception) {
            observer.onError(Status.INVALID_ARGUMENT.withDescription("specialty_ids must be UUIDs").asException());
            return;
        }
        SpecialtyServicesResponse.Builder response = SpecialtyServicesResponse.newBuilder();
        services.listServices(false).stream()
                .filter(service -> specialtyIds.contains(service.specialtyId())
                        || service.compatibleSpecialtyIds().stream().anyMatch(specialtyIds::contains))
                .forEach(service -> response.addServices(ServiceSummary.newBuilder()
                        .setId(service.id().toString())
                        .setCode(service.code())
                        .setName(service.name())
                        .setDurationMinutes(service.durationMinutes())));
        observer.onNext(response.build());
        observer.onCompleted();
    }

    @Override
    public void listSpecialties(ListSpecialtiesRequest request, StreamObserver<ListSpecialtiesResponse> observer) {
        Set<UUID> wanted;
        try {
            wanted = request.getSpecialtyIdsList().stream().map(UUID::fromString).collect(Collectors.toSet());
        } catch (IllegalArgumentException exception) {
            observer.onError(Status.INVALID_ARGUMENT.withDescription("specialty_ids must be UUIDs").asException());
            return;
        }
        ListSpecialtiesResponse.Builder response = ListSpecialtiesResponse.newBuilder();
        services.listSpecialties(true).stream()
                .filter(specialty -> wanted.isEmpty() || wanted.contains(specialty.id()))
                .forEach(specialty -> response.addSpecialties(SpecialtySummary.newBuilder()
                        .setId(specialty.id().toString())
                        .setName(specialty.name())
                        .setActive(specialty.active())));
        observer.onNext(response.build());
        observer.onCompleted();
    }

    @Override
    public void validateServiceAndSpecialist(ValidationRequest request, StreamObserver<ValidationResponse> observer) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof Jwt jwt)) {
            observer.onError(Status.UNAUTHENTICATED.withDescription("A valid token is required").asException());
            return;
        }
        UUID serviceId;
        UUID specialistId;
        try {
            serviceId = UUID.fromString(request.getServiceId());
            specialistId = UUID.fromString(request.getSpecialistId());
        } catch (IllegalArgumentException exception) {
            observer.onError(Status.INVALID_ARGUMENT.withDescription("service_id and specialist_id must be UUIDs")
                    .asException());
            return;
        }
        compatibility.validate(serviceId, specialistId, jwt.getTokenValue()).whenComplete((result, failure) -> {
            if (failure == null) {
                observer.onNext(toResponse(result));
                observer.onCompleted();
            } else {
                observer.onError(toStatus(failure).asException());
            }
        });
    }

    private static ValidationResponse toResponse(CompatibilityResult result) {
        ValidationResponse.Builder response = ValidationResponse.newBuilder().setValid(result.compatible());
        if (!result.compatible()) {
            response.setRejectionReason(RejectionReason.valueOf(result.reason().name()));
        }
        OphthalmicService service = result.service();
        if (service != null) {
            response.setDurationMinutes(service.durationMinutes())
                    .setPrice(service.price().toPlainString())
                    .setServiceName(service.name());
        }
        return response.build();
    }

    private static Status toStatus(Throwable failure) {
        Throwable cause = failure;
        while (cause instanceof CompletionException && cause.getCause() != null) {
            cause = cause.getCause();
        }
        if (cause instanceof SpecialistAccessDeniedException) {
            return Status.PERMISSION_DENIED.withDescription("The specialist directory rejected the caller");
        }
        if (cause instanceof SpecialistDirectoryUnavailableException) {
            return Status.UNAVAILABLE.withDescription("The specialist directory is unavailable");
        }
        return Status.INTERNAL.withDescription("The validation could not be completed");
    }
}
