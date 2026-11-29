package org.forafdate.mspatients.service;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.UUID;
import org.forafdate.mspatients.error.ProfileRequestException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.Assert;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class PatientSessionClient {

    private final RestClient auth;

    public PatientSessionClient(@Value("${patients.auth.base-url}") String baseUrl,
            @Value("${patients.auth.service-key}") String serviceKey) {
        Assert.hasText(baseUrl, "PATIENTS_AUTH_BASE_URL is required");
        Assert.hasText(serviceKey, "PATIENTS_AUTH_SERVICE_KEY is required");
        var requestFactory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2)).build());
        requestFactory.setReadTimeout(Duration.ofSeconds(3));
        this.auth = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .defaultHeader("X-Patients-Service-Key", serviceKey)
                .build();
    }

    public UUID requirePatientAccount(String authorization) {
        if (authorization == null || !authorization.regionMatches(true, 0, "Bearer ", 0, 7)
                || authorization.substring(7).isBlank()) {
            throw new ProfileRequestException(HttpStatus.UNAUTHORIZED, "SESSION_REQUIRED");
        }

        PatientIdentity identity;
        try {
            identity = auth.get()
                    .uri("/internal/auth/patient-session")
                    .header(HttpHeaders.AUTHORIZATION, authorization)
                    .retrieve()
                    .onStatus(HttpStatus.UNAUTHORIZED::equals, (request, response) -> {
                        throw new ProfileRequestException(HttpStatus.UNAUTHORIZED, "SESSION_INVALID");
                    })
                    .body(PatientIdentity.class);
        } catch (RestClientException exception) {
            throw new ProfileRequestException(HttpStatus.SERVICE_UNAVAILABLE, "AUTH_UNAVAILABLE");
        }

        if (identity == null || identity.accountId() == null || identity.role() == null) {
            throw new ProfileRequestException(HttpStatus.SERVICE_UNAVAILABLE, "AUTH_UNAVAILABLE");
        }
        if (!"PATIENT".equals(identity.role())) {
            throw new ProfileRequestException(HttpStatus.UNAUTHORIZED, "SESSION_INVALID");
        }
        return identity.accountId();
    }

    private record PatientIdentity(UUID accountId, String role) {
    }
}
