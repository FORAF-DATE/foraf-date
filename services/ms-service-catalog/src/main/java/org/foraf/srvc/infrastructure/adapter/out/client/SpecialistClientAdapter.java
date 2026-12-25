package org.foraf.srvc.infrastructure.adapter.out.client;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import io.github.resilience4j.timelimiter.annotation.TimeLimiter;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.stream.Collectors;
import org.foraf.srvc.domain.exception.SpecialistAccessDeniedException;
import org.foraf.srvc.domain.exception.SpecialistDirectoryUnavailableException;
import org.foraf.srvc.domain.model.SpecialistSummary;
import org.foraf.srvc.domain.port.out.SpecialistDirectory;
import org.foraf.srvc.infrastructure.config.CorrelationIdFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Reads specialists from MS-Medical-Professionals with the caller's own token, or with the shared secret of the
 * platform when another service asks. The call runs on a virtual thread
 * under a time limit, is retried with backoff, and trips a circuit breaker when the service keeps failing; once
 * those policies give up, the failure is reported as {@link SpecialistDirectoryUnavailableException}.
 */
@Component
public class SpecialistClientAdapter implements SpecialistDirectory {

    static final String INSTANCE = "specialistClient";
    private static final String SPECIALISTS_PATH = "/api/v1/medical-professionals/specialists";
    private static final String SPECIALIST_PATH = SPECIALISTS_PATH + "/{id}";
    private static final String INTERNAL_SPECIALISTS_PATH = "/internal/v1/medical-professionals/specialists";

    private static final Logger log = LoggerFactory.getLogger(SpecialistClientAdapter.class);

    private final RestClient restClient;
    private final Executor executor;

    private final String internalSecret;

    public SpecialistClientAdapter(RestClient specialistRestClient, Executor specialistClientExecutor,
                                   @Value("${srvc.medp.internal-secret}") String internalSecret) {
        this.restClient = specialistRestClient;
        this.executor = specialistClientExecutor;
        this.internalSecret = internalSecret;
    }

    @Override
    @Retry(name = INSTANCE, fallbackMethod = "unavailable")
    @CircuitBreaker(name = INSTANCE)
    @TimeLimiter(name = INSTANCE)
    public CompletionStage<Optional<SpecialistSummary>> findSpecialist(UUID specialistId, String bearerToken) {
        String correlationId = MDC.get(CorrelationIdFilter.MDC_KEY);
        return CompletableFuture.supplyAsync(() -> fetch(specialistId, bearerToken, correlationId), executor);
    }

    @Override
    @Retry(name = INSTANCE, fallbackMethod = "unavailableList")
    @CircuitBreaker(name = INSTANCE)
    @TimeLimiter(name = INSTANCE)
    public CompletionStage<List<SpecialistSummary>> findActiveBySpecialty(UUID specialtyId, String bearerToken) {
        String correlationId = MDC.get(CorrelationIdFilter.MDC_KEY);
        return CompletableFuture.supplyAsync(() -> fetchActiveBySpecialty(specialtyId, bearerToken, correlationId),
                executor);
    }

    private Optional<SpecialistSummary> fetch(UUID specialistId, String bearerToken, String correlationId) {
        return request(restClient.get().uri(SPECIALIST_PATH, specialistId), bearerToken, correlationId)
                .exchange((req, response) -> {
                    int status = response.getStatusCode().value();
                    if (status == 404) {
                        return Optional.<SpecialistSummary>empty();
                    }
                    rejectFailure(response.getStatusCode().isError(), status);
                    return Optional.of(response.bodyTo(MedpSpecialist.class).toSummary());
                });
    }

    private List<SpecialistSummary> fetchActiveBySpecialty(UUID specialtyId, String bearerToken,
                                                           String correlationId) {
        String path = bearerToken == null ? INTERNAL_SPECIALISTS_PATH : SPECIALISTS_PATH;
        return request(restClient.get().uri(uri -> uri.path(path)
                        .queryParam("specialtyId", specialtyId).queryParam("status", "ACTIVE").build()),
                bearerToken, correlationId)
                .exchange((req, response) -> {
                    rejectFailure(response.getStatusCode().isError(), response.getStatusCode().value());
                    List<MedpSpecialist> body = response.bodyTo(new ParameterizedTypeReference<>() { });
                    return body == null ? List.<SpecialistSummary>of()
                            : body.stream().map(MedpSpecialist::toSummary).filter(SpecialistSummary::active).toList();
                });
    }

    /** Without a user token the request is made as this service, on the internal endpoints. */
    private RestClient.RequestHeadersSpec<?> request(RestClient.RequestHeadersSpec<?> spec,
                                                     String bearerToken, String correlationId) {
        RestClient.RequestHeadersSpec<?> request = bearerToken == null
                ? spec.header("X-Internal-Secret", internalSecret)
                : spec.header(HttpHeaders.AUTHORIZATION, "Bearer " + bearerToken);
        return correlationId == null ? request : request.header(CorrelationIdFilter.HEADER, correlationId);
    }

    private static void rejectFailure(boolean error, int status) {
        if (status == 401 || status == 403) {
            throw new SpecialistAccessDeniedException(status);
        }
        if (error) {
            throw new IllegalStateException("MS-Medical-Professionals answered with status " + status);
        }
    }

    /** Reached once retries are exhausted, the circuit is open, or a call timed out. */
    @SuppressWarnings("unused")
    private CompletionStage<Optional<SpecialistSummary>> unavailable(UUID specialistId, String bearerToken,
                                                                     Throwable failure) {
        return CompletableFuture.failedFuture(toDomainFailure(specialistId, failure));
    }

    @SuppressWarnings("unused")
    private CompletionStage<List<SpecialistSummary>> unavailableList(UUID specialtyId, String bearerToken,
                                                                     Throwable failure) {
        return CompletableFuture.failedFuture(toDomainFailure(specialtyId, failure));
    }

    private RuntimeException toDomainFailure(UUID subjectId, Throwable failure) {
        Throwable cause = failure;
        while (cause instanceof CompletionException && cause.getCause() != null) {
            cause = cause.getCause();
        }
        if (cause instanceof SpecialistAccessDeniedException denied) {
            return denied;
        }
        log.warn("MS-Medical-Professionals is unavailable for {}: {}", subjectId, cause.toString());
        return new SpecialistDirectoryUnavailableException("MS-Medical-Professionals is unavailable", cause);
    }

    private record MedpSpecialist(UUID id, String fullName, String status, List<MedpSpecialty> specialties,
                                  List<MedpService> services) {

        SpecialistSummary toSummary() {
            Set<UUID> specialtyIds = specialties == null ? Set.of()
                    : specialties.stream().map(MedpSpecialty::id).collect(Collectors.toSet());
            Set<UUID> serviceIds = services == null ? Set.of()
                    : services.stream().map(MedpService::id).collect(Collectors.toSet());
            return new SpecialistSummary(id, fullName, "ACTIVE".equals(status), specialtyIds, serviceIds);
        }
    }

    private record MedpSpecialty(UUID id) {
    }

    private record MedpService(UUID id) {
    }
}
