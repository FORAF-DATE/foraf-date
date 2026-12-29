package org.foraf.pay.adapter.out.client;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.foraf.pay.application.port.DependencyUnavailableException;
import org.foraf.pay.application.port.Patients;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** The internal endpoints of MS-Patients, opened by a shared secret. */
@Component
class PatientsClient implements Patients {

    private static final int MAX_IDS = 100;
    private static final String PATH = "/internal/v1/patients";

    private final RestClient client;

    PatientsClient(@Value("${pay.patients.base-url}") String baseUrl,
                   @Value("${pay.patients.secret}") String secret) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1)).build());
        factory.setReadTimeout(Duration.ofSeconds(2));
        this.client = RestClient.builder().baseUrl(baseUrl).requestFactory(factory)
                .defaultHeader("X-Internal-Secret", secret)
                .build();
    }

    record Identity(UUID patientId, String fullName, String identificationNumber) {
    }

    @Override
    @Retry(name = "patients", fallbackMethod = "noPatient")
    @CircuitBreaker(name = "patients")
    public Optional<Patient> byIdentification(String identificationNumber) {
        // The search also matches names, so only the exact number counts.
        return client.get().uri(PATH + "/search?term={term}", identificationNumber).retrieve()
                .body(new ParameterizedTypeReference<List<Identity>>() {
                }).stream()
                .filter(found -> identificationNumber.equals(found.identificationNumber()))
                .findFirst()
                .map(found -> new Patient(found.patientId(), found.fullName()));
    }

    @Override
    @Retry(name = "patients", fallbackMethod = "noNames")
    @CircuitBreaker(name = "patients")
    public Map<UUID, String> names(Set<UUID> patientIds) {
        List<UUID> ids = List.copyOf(patientIds);
        var names = new java.util.HashMap<UUID, String>();
        for (int from = 0; from < ids.size(); from += MAX_IDS) {
            String batch = ids.subList(from, Math.min(from + MAX_IDS, ids.size())).stream()
                    .map(UUID::toString).collect(Collectors.joining(","));
            client.get().uri(PATH + "/names?ids={ids}", batch).retrieve()
                    .body(new ParameterizedTypeReference<List<Patient>>() {
                    }).forEach(found -> names.put(found.patientId(), found.fullName()));
        }
        return names;
    }

    Optional<Patient> noPatient(String identificationNumber, Throwable failure) {
        throw unavailable();
    }

    Map<UUID, String> noNames(Set<UUID> patientIds, Throwable failure) {
        throw unavailable();
    }

    private static DependencyUnavailableException unavailable() {
        return new DependencyUnavailableException("Patients are not available");
    }
}
