package org.foraf.cord.adapter.client;

import java.util.List;
import java.util.UUID;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.foraf.cord.domain.NotFoundException;
import org.foraf.cord.usecase.port.Patients;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
class PatientsClient implements Patients {

    private final RestClient client;

    PatientsClient(@Value("${cord.patients.base-url}") String baseUrl, @Value("${cord.patients.secret}") String secret) {
        this.client = PlatformClient.to(baseUrl).defaultHeader("X-Internal-Secret", secret).build();
    }

    record PatientName(UUID patientId, String fullName) {
    }

    @Override
    @Retry(name = "patients")
    @CircuitBreaker(name = "patients")
    public String name(UUID patientId) {
        List<PatientName> found = client.get().uri("/internal/v1/patients/names?ids={id}", patientId).retrieve()
                .body(new ParameterizedTypeReference<>() {
                });
        if (found == null || found.isEmpty()) {
            throw new NotFoundException("The patient has no profile");
        }
        return found.getFirst().fullName();
    }
}
