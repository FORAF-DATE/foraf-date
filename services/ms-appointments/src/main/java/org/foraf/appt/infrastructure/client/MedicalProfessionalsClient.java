package org.foraf.appt.infrastructure.client;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.foraf.appt.application.port.SlotProvider;
import org.foraf.appt.domain.TimeSlot;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class MedicalProfessionalsClient implements SlotProvider {

    private final RestClient client;

    public MedicalProfessionalsClient(@Value("${appt.medp.base-url}") String baseUrl,
                                      @Value("${appt.medp.secret}") String secret) {
        this.client = PlatformClient.create(baseUrl, secret);
    }

    @Override
    @Retry(name = "medicalProfessionals")
    @CircuitBreaker(name = "medicalProfessionals")
    public List<TimeSlot> workingSlots(UUID specialistId, UUID serviceId, LocalDate from, LocalDate to) {
        AvailableSlots found = client.get()
                .uri("/internal/v1/medical-professionals/specialists/{id}/available-slots"
                        + "?serviceId={serviceId}&from={from}&to={to}", specialistId, serviceId, from, to)
                .retrieve()
                .body(AvailableSlots.class);
        return found.slots().stream().map(slot -> new TimeSlot(slot.startAt(), slot.endAt())).toList();
    }

    record AvailableSlots(List<Slot> slots) {
    }

    record Slot(Instant startAt, Instant endAt) {
    }
}
