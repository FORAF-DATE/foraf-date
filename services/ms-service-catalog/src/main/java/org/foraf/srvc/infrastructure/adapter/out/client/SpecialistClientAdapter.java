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
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Reads specialists from MS-Medical-Professionals with the caller's own token. The call runs on a virtual thread
 * under a time limit, is retried with backoff, and trips a circuit breaker when the service keeps failing; once
 * those policies give up, the failure is reported as {@link SpecialistDirectoryUnavailableException}.
 */
@Component
public class SpecialistClientAdapter implements SpecialistDirectory {

    static final String INSTANCE = "specialistClient";
    private static final String SPECIALIST_PATH = "/api/v1/medical-professionals/specialists/{id}";

    private static final Logger log = LoggerFactory.getLogger(SpecialistClientAdapter.class);

    private final RestClient restClient;
    private final Executor executor;

    public SpecialistClientAdapter(RestClient specialistRestClient, Executor specialistClientExecutor) {
        this.restClient = specialistRestClient;
        this.executor = specialistClientExecutor;
    }

    @Override
    @Retry(name = INSTANCE, fallbackMethod = "unavailable")
    @CircuitBreaker(name = INSTANCE)
    @TimeLimiter(name = INSTANCE)
    public CompletionStage<Optional<SpecialistSummary>> findSpecialist(UUID specialistId, String bearerToken) {
        String correlationId = MDC.get(CorrelationIdFilter.MDC_KEY);
        return CompletableFuture.supplyAsync(() -> fetch(specialistId, bearerToken, correlationId), executor);
    }

    private Optional<SpecialistSummary> fetch(UUID specialistId, String bearerToken, String correlationId) {
        RestClient.RequestHeadersSpec<?> request = restClient.get().uri(SPECIALIST_PATH, specialistId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearerToken);
        if (correlationId != null) {
            request = request.header(CorrelationIdFilter.HEADER, correlationId);
        }
        return request.exchange((req, response) -> {
            int status = response.getStatusCode().value();
            if (status == 404) {
                return Optional.<SpecialistSummary>empty();
            }
            if (status == 401 || status == 403) {
                throw new SpecialistAccessDeniedException(status);
            }
            if (response.getStatusCode().isError()) {
                throw new IllegalStateException("MS-Medical-Professionals answered with status " + status);
            }
            MedpSpecialist body = response.bodyTo(MedpSpecialist.class);
            return Optional.of(body.toSummary());
        });
    }

    /** Reached once retries are exhausted, the circuit is open, or a call timed out. */
    @SuppressWarnings("unused")
    private CompletionStage<Optional<SpecialistSummary>> unavailable(UUID specialistId, String bearerToken,
                                                                     Throwable failure) {
        Throwable cause = failure;
        while (cause instanceof CompletionException && cause.getCause() != null) {
            cause = cause.getCause();
        }
        if (cause instanceof SpecialistAccessDeniedException denied) {
            return CompletableFuture.failedFuture(denied);
        }
        log.warn("MS-Medical-Professionals is unavailable for specialist {}: {}", specialistId, cause.toString());
        return CompletableFuture.failedFuture(new SpecialistDirectoryUnavailableException(
                "MS-Medical-Professionals is unavailable", cause));
    }

    private record MedpSpecialist(UUID id, String status, List<MedpSpecialty> specialties) {

        SpecialistSummary toSummary() {
            Set<UUID> specialtyIds = specialties == null ? Set.of()
                    : specialties.stream().map(MedpSpecialty::id).collect(Collectors.toSet());
            return new SpecialistSummary(id, "ACTIVE".equals(status), specialtyIds);
        }
    }

    private record MedpSpecialty(UUID id) {
    }
}
