package org.foraf.cord.adapter.client;

import java.util.List;
import java.util.UUID;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.foraf.cord.domain.NotFoundException;
import org.foraf.cord.usecase.port.Appointments;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

@Component
class AppointmentsClient implements Appointments {

    private final RestClient client;

    AppointmentsClient(@Value("${cord.appointments.base-url}") String baseUrl,
                       @Value("${cord.appointments.secret}") String secret) {
        this.client = PlatformClient.to(baseUrl).defaultHeader("X-Internal-Secret", secret).build();
    }

    @Override
    @Retry(name = "appointments")
    @CircuitBreaker(name = "appointments")
    public Appointment find(UUID appointmentId) {
        try {
            return client.get().uri("/internal/v1/appointments/{id}/clinical-context", appointmentId)
                    .retrieve().body(Appointment.class);
        } catch (HttpClientErrorException.NotFound missing) {
            throw new NotFoundException("The appointment does not exist");
        }
    }

    @Override
    @Retry(name = "appointments")
    @CircuitBreaker(name = "appointments")
    public List<Appointment> ofPatient(UUID patientId) {
        return client.get().uri("/internal/v1/appointments/clinical-history?patientId={id}", patientId)
                .retrieve().body(new ParameterizedTypeReference<>() {
                });
    }
}
