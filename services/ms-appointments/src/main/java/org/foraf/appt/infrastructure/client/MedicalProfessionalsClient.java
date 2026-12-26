package org.foraf.appt.infrastructure.client;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.foraf.appt.application.port.NotFoundException;
import org.foraf.appt.application.port.SlotProvider;
import org.foraf.appt.application.port.SpecialistDirectory;
import org.foraf.appt.domain.TimeSlot;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

@Component
public class MedicalProfessionalsClient implements SlotProvider, SpecialistDirectory {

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

    @Override
    @Retry(name = "medicalProfessionals")
    @CircuitBreaker(name = "medicalProfessionals")
    public Map<UUID, String> names(Set<UUID> specialistIds) {
        return client.get()
                .uri(uri -> uri.path("/internal/v1/medical-professionals/specialists")
                        .queryParam("ids", specialistIds.toArray()).build())
                .retrieve()
                .body(new ParameterizedTypeReference<List<NamedSpecialist>>() {
                })
                .stream()
                .collect(Collectors.toMap(NamedSpecialist::id, NamedSpecialist::fullName));
    }

    /** Asked with the ophthalmologist's own token: medical professionals know which profile is theirs. */
    @Override
    @Retry(name = "medicalProfessionals")
    @CircuitBreaker(name = "medicalProfessionals")
    public UUID ownSpecialistId(String bearerToken) {
        try {
            return client.get().uri("/api/v1/medical-professionals/specialists/me")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearerToken)
                    .retrieve()
                    .body(NamedSpecialist.class)
                    .id();
        } catch (HttpClientErrorException.NotFound missing) {
            throw new NotFoundException("The account has no specialist profile");
        }
    }

    record NamedSpecialist(UUID id, String fullName) {
    }

    record AvailableSlots(List<Slot> slots) {
    }

    record Slot(Instant startAt, Instant endAt) {
    }
}
