package org.foraf.appt.infrastructure.client;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.foraf.appt.application.port.PatientDirectory;
import org.foraf.appt.application.port.PatientMatch;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class PatientsClient implements PatientDirectory {

    private final RestClient client;

    public PatientsClient(@Value("${appt.patients.base-url}") String baseUrl,
                          @Value("${appt.patients.secret}") String secret) {
        this.client = PlatformClient.create(baseUrl, secret);
    }

    @Override
    @Retry(name = "patients")
    @CircuitBreaker(name = "patients")
    public boolean hasProfile(UUID patientId) {
        return !client.get().uri("/internal/v1/patients/names?ids={id}", patientId).retrieve()
                .body(new ParameterizedTypeReference<List<Object>>() {
                })
                .isEmpty();
    }

    @Override
    @Retry(name = "patients")
    @CircuitBreaker(name = "patients")
    public List<PatientMatch> search(String term) {
        return client.get().uri("/internal/v1/patients/search?term={term}", term).retrieve()
                .body(new ParameterizedTypeReference<List<PatientMatch>>() {
                });
    }

    @Override
    @Retry(name = "patients")
    @CircuitBreaker(name = "patients")
    public Map<UUID, String> names(Set<UUID> patientIds) {
        return client.get()
                .uri(uri -> uri.path("/internal/v1/patients/names").queryParam("ids", patientIds.toArray()).build())
                .retrieve()
                .body(new ParameterizedTypeReference<List<NamedPatient>>() {
                })
                .stream()
                .collect(Collectors.toMap(NamedPatient::patientId, NamedPatient::fullName));
    }

    record NamedPatient(UUID patientId, String fullName) {
    }
}
