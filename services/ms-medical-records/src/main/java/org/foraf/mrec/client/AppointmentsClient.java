package org.foraf.mrec.client;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.util.List;
import java.util.UUID;
import org.foraf.mrec.model.AppointmentSummary;
import org.foraf.mrec.model.NotFoundException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

@Component
public class AppointmentsClient implements Appointments {

    private final RestClient client;

    public AppointmentsClient(@Value("${mrec.appointments.base-url}") String baseUrl,
                              @Value("${mrec.appointments.secret}") String secret) {
        this.client = PlatformClient.to(baseUrl).defaultHeader("X-Internal-Secret", secret).build();
    }

    @Override
    @Retry(name = "appointments")
    @CircuitBreaker(name = "appointments")
    public AppointmentSummary find(UUID appointmentId) {
        try {
            return client.get().uri("/internal/v1/appointments/{id}/clinical-context", appointmentId)
                    .retrieve().body(AppointmentSummary.class);
        } catch (HttpClientErrorException.NotFound missing) {
            throw new NotFoundException("The appointment does not exist");
        }
    }

    @Override
    @Retry(name = "appointments")
    @CircuitBreaker(name = "appointments")
    public List<AppointmentSummary> ofPatient(UUID patientId) {
        return client.get().uri("/internal/v1/appointments/clinical-history?patientId={id}", patientId)
                .retrieve().body(new ParameterizedTypeReference<>() {
                });
    }
}
