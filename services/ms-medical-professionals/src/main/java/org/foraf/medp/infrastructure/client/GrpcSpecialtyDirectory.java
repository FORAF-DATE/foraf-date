package org.foraf.medp.infrastructure.client;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import io.github.resilience4j.timelimiter.annotation.TimeLimiter;
import io.grpc.ManagedChannel;
import io.grpc.Metadata;
import io.grpc.stub.MetadataUtils;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import org.foraf.medp.application.port.SpecialtyDirectory;
import org.foraf.medp.domain.ServiceCatalogUnavailableException;
import org.foraf.medp.domain.Specialty;
import org.foraf.medp.infrastructure.client.proto.CatalogValidationServiceGrpc;
import org.foraf.medp.infrastructure.client.proto.ListSpecialtiesRequest;
import org.foraf.medp.infrastructure.config.ServiceCatalogProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Calls {@code ListSpecialties} on MS-Service-Catalog over gRPC, forwarding the caller's JWT, with the same time
 * limit, retry and circuit breaker as the other catalog calls. Once those policies give up it fails with
 * {@link ServiceCatalogUnavailableException}.
 */
@Component
public class GrpcSpecialtyDirectory implements SpecialtyDirectory {

    private static final Logger log = LoggerFactory.getLogger(GrpcSpecialtyDirectory.class);
    private static final Metadata.Key<String> AUTHORIZATION =
            Metadata.Key.of("authorization", Metadata.ASCII_STRING_MARSHALLER);

    private final ManagedChannel channel;
    private final Executor executor;
    private final ServiceCatalogProperties properties;

    public GrpcSpecialtyDirectory(ManagedChannel serviceCatalogChannel, Executor serviceCatalogExecutor,
                                  ServiceCatalogProperties properties) {
        this.channel = serviceCatalogChannel;
        this.executor = serviceCatalogExecutor;
        this.properties = properties;
    }

    @Override
    @Retry(name = GrpcSpecialtyServiceDirectory.INSTANCE, fallbackMethod = "unavailable")
    @CircuitBreaker(name = GrpcSpecialtyServiceDirectory.INSTANCE)
    @TimeLimiter(name = GrpcSpecialtyServiceDirectory.INSTANCE)
    public CompletionStage<List<Specialty>> findByIds(Collection<UUID> ids, String token) {
        return CompletableFuture.supplyAsync(() -> fetch(ids, token), executor);
    }

    private List<Specialty> fetch(Collection<UUID> ids, String token) {
        Metadata headers = new Metadata();
        headers.put(AUTHORIZATION, "Bearer " + token);
        ListSpecialtiesRequest request = ListSpecialtiesRequest.newBuilder()
                .addAllSpecialtyIds(ids.stream().map(UUID::toString).sorted().toList())
                .build();
        return CatalogValidationServiceGrpc.newBlockingStub(channel)
                .withInterceptors(MetadataUtils.newAttachHeadersInterceptor(headers))
                .withDeadlineAfter(properties.readTimeout().toMillis(), TimeUnit.MILLISECONDS)
                .listSpecialties(request)
                .getSpecialtiesList().stream()
                .map(specialty -> new Specialty(UUID.fromString(specialty.getId()), specialty.getName(),
                        specialty.getActive()))
                .toList();
    }

    /** Reached once retries are exhausted, the circuit is open, or a call timed out. */
    @SuppressWarnings("unused")
    private CompletionStage<List<Specialty>> unavailable(Collection<UUID> ids, String token, Throwable failure) {
        Throwable cause = failure;
        while (cause instanceof CompletionException && cause.getCause() != null) {
            cause = cause.getCause();
        }
        log.warn("MS-ServiceCatalog did not list the specialties: {}", cause.toString());
        return CompletableFuture.failedFuture(
                new ServiceCatalogUnavailableException("MS-ServiceCatalog is unavailable", cause));
    }
}
