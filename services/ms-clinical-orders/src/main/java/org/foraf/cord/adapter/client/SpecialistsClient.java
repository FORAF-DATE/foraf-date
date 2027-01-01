package org.foraf.cord.adapter.client;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.util.UUID;
import org.foraf.cord.domain.NotFoundException;
import org.foraf.cord.usecase.port.Specialists;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

@Component
public class SpecialistsClient implements Specialists {

    private final RestClient client;

    public SpecialistsClient(@Value("${cord.medp.base-url}") String baseUrl) {
        this.client = PlatformClient.to(baseUrl).build();
    }

    @Override
    @Retry(name = "medicalProfessionals")
    @CircuitBreaker(name = "medicalProfessionals")
    public UUID own(String bearerToken) {
        try {
            return client.get().uri("/api/v1/medical-professionals/specialists/me")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearerToken)
                    .retrieve()
                    .body(OwnProfile.class)
                    .id();
        } catch (HttpClientErrorException.NotFound missing) {
            throw new NotFoundException("The account has no specialist profile");
        }
    }

    record OwnProfile(UUID id) {
    }
}
