package org.foraf.medp.infrastructure.client;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import io.github.resilience4j.timelimiter.annotation.TimeLimiter;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import org.foraf.medp.application.port.ServiceCatalog;
import org.foraf.medp.domain.CatalogService;
import org.foraf.medp.domain.ServiceCatalogUnavailableException;
import org.foraf.medp.infrastructure.config.ServiceCatalogProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Reads a service from the public {@code GET /api/v1/services/{id}} of MS-ServiceCatalog, without a user token. The
 * call runs on a virtual thread under a time limit, is retried with backoff and jitter, and trips a circuit breaker
 * when the catalog keeps failing. Once those policies give up, the last answer about that service is reused for the
 * configured time; without one, the failure is reported as {@link ServiceCatalogUnavailableException}.
 */
@Component
public class ServiceCatalogClientAdapter implements ServiceCatalog {

    static final String INSTANCE = "serviceCatalog";
    private static final String SERVICE_PATH = "/api/v1/services/{id}";

    private static final Logger log = LoggerFactory.getLogger(ServiceCatalogClientAdapter.class);

    private final RestClient restClient;
    private final Executor executor;
    private final ServiceCatalogProperties properties;
    private final Map<UUID, LastKnown> lastKnown = new ConcurrentHashMap<>();

    public ServiceCatalogClientAdapter(RestClient serviceCatalogRestClient, Executor serviceCatalogExecutor,
                                       ServiceCatalogProperties properties) {
        this.restClient = serviceCatalogRestClient;
        this.executor = serviceCatalogExecutor;
        this.properties = properties;
    }

    @Override
    @Retry(name = INSTANCE, fallbackMethod = "unavailable")
    @CircuitBreaker(name = INSTANCE)
    @TimeLimiter(name = INSTANCE)
    public CompletionStage<Optional<CatalogService>> findService(UUID serviceId) {
        return CompletableFuture.supplyAsync(() -> fetch(serviceId), executor);
    }

    @Override
    public void forget(UUID serviceId) {
        lastKnown.remove(serviceId);
    }

    private Optional<CatalogService> fetch(UUID serviceId) {
        return restClient.get().uri(SERVICE_PATH, serviceId).exchange((request, response) -> {
            int status = response.getStatusCode().value();
            if (status == 404) {
                lastKnown.remove(serviceId);
                return Optional.<CatalogService>empty();
            }
            if (response.getStatusCode().isError()) {
                throw new IllegalStateException("MS-ServiceCatalog answered with status " + status);
            }
            CatalogService service = response.bodyTo(CatalogServiceBody.class).toService();
            lastKnown.put(serviceId, new LastKnown(service, Instant.now().plus(properties.fallbackTtl())));
            return Optional.of(service);
        });
    }

    /** Reached once retries are exhausted, the circuit is open, or a call timed out. */
    @SuppressWarnings("unused")
    private CompletionStage<Optional<CatalogService>> unavailable(UUID serviceId, Throwable failure) {
        Throwable cause = failure;
        while (cause instanceof CompletionException && cause.getCause() != null) {
            cause = cause.getCause();
        }
        LastKnown known = lastKnown.get(serviceId);
        if (known != null && known.expiresAt().isAfter(Instant.now())) {
            log.warn("MS-ServiceCatalog is unavailable; using the last known data of service {}: {}", serviceId,
                    cause.toString());
            return CompletableFuture.completedFuture(Optional.of(known.service()));
        }
        lastKnown.remove(serviceId);
        log.warn("MS-ServiceCatalog is unavailable for service {}: {}", serviceId, cause.toString());
        return CompletableFuture.failedFuture(
                new ServiceCatalogUnavailableException("MS-ServiceCatalog is unavailable", cause));
    }

    private record LastKnown(CatalogService service, Instant expiresAt) {
    }

    private record CatalogServiceBody(UUID id, UUID specialtyId, List<UUID> compatibleSpecialtyIds,
                                      int durationMinutes, boolean active) {

        CatalogService toService() {
            return new CatalogService(id, durationMinutes, active, specialtyId,
                    compatibleSpecialtyIds == null ? null : Set.copyOf(compatibleSpecialtyIds));
        }
    }
}
