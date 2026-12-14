package org.foraf.medp.infrastructure.client;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import io.github.resilience4j.timelimiter.annotation.TimeLimiter;
import io.grpc.ManagedChannel;
import io.grpc.Metadata;
import io.grpc.stub.MetadataUtils;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import org.foraf.medp.application.port.SpecialtyServiceDirectory;
import org.foraf.medp.domain.OfferedService;
import org.foraf.medp.domain.ServiceCatalogUnavailableException;
import org.foraf.medp.infrastructure.client.proto.CatalogValidationServiceGrpc;
import org.foraf.medp.infrastructure.client.proto.SpecialtyServicesRequest;
import org.foraf.medp.infrastructure.config.ServiceCatalogProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Calls {@code ListServicesBySpecialties} on MS-Service-Catalog over gRPC, forwarding the caller's JWT. The call runs
 * on a virtual thread under a time limit, is retried with backoff, and trips a circuit breaker when the catalog keeps
 * failing; once those policies give up it fails with {@link ServiceCatalogUnavailableException}.
 */
@Component
public class GrpcSpecialtyServiceDirectory implements SpecialtyServiceDirectory {

    static final String INSTANCE = "serviceCatalogGrpc";

    private static final Logger log = LoggerFactory.getLogger(GrpcSpecialtyServiceDirectory.class);
    private static final Metadata.Key<String> AUTHORIZATION =
            Metadata.Key.of("authorization", Metadata.ASCII_STRING_MARSHALLER);

    private final ManagedChannel channel;
    private final Executor executor;
    private final ServiceCatalogProperties properties;

    public GrpcSpecialtyServiceDirectory(ManagedChannel serviceCatalogChannel, Executor serviceCatalogExecutor,
                                         ServiceCatalogProperties properties) {
        this.channel = serviceCatalogChannel;
        this.executor = serviceCatalogExecutor;
        this.properties = properties;
    }

    @Override
    @Retry(name = INSTANCE, fallbackMethod = "unavailable")
    @CircuitBreaker(name = INSTANCE)
    @TimeLimiter(name = INSTANCE)
    public CompletionStage<List<OfferedService>> findBySpecialties(Set<UUID> specialtyIds, String token) {
        return CompletableFuture.supplyAsync(() -> fetch(specialtyIds, token), executor);
    }

    private List<OfferedService> fetch(Set<UUID> specialtyIds, String token) {
        Metadata headers = new Metadata();
        headers.put(AUTHORIZATION, "Bearer " + token);
        SpecialtyServicesRequest request = SpecialtyServicesRequest.newBuilder()
                .addAllSpecialtyIds(specialtyIds.stream().map(UUID::toString).sorted().toList())
                .build();
        return CatalogValidationServiceGrpc.newBlockingStub(channel)
                .withInterceptors(MetadataUtils.newAttachHeadersInterceptor(headers))
                .withDeadlineAfter(properties.readTimeout().toMillis(), TimeUnit.MILLISECONDS)
                .listServicesBySpecialties(request)
                .getServicesList().stream()
                .map(service -> new OfferedService(UUID.fromString(service.getId()), service.getCode(),
                        service.getName(), service.getDurationMinutes()))
                .toList();
    }

    /** Reached once retries are exhausted, the circuit is open, or a call timed out. */
    @SuppressWarnings("unused")
    private CompletionStage<List<OfferedService>> unavailable(Set<UUID> specialtyIds, String token, Throwable failure) {
        Throwable cause = failure;
        while (cause instanceof CompletionException && cause.getCause() != null) {
            cause = cause.getCause();
        }
        log.warn("MS-ServiceCatalog did not list the services by specialty: {}", cause.toString());
        return CompletableFuture.failedFuture(
                new ServiceCatalogUnavailableException("MS-ServiceCatalog is unavailable", cause));
    }
}
