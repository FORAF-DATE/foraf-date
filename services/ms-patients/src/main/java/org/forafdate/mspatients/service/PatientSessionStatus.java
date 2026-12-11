package org.forafdate.mspatients.service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.io.IOException;
import org.forafdate.mspatients.error.ProfileRequestException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class PatientSessionStatus {
    private final URI endpoint;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

    public PatientSessionStatus(@Value("${patients.auth.base-url:http://localhost:8080}") String authBaseUrl) {
        endpoint = URI.create(authBaseUrl.replaceAll("/+$", "") + "/api/auth/patients/me");
    }

    public void requireActive(String authorization) {
        HttpRequest request = HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(3))
                .header("Authorization", authorization).GET().build();
        try {
            int status = client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
            if (status >= 200 && status < 300) return;
            if (status == 401 || status == 403) {
                throw new ProfileRequestException(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        } catch (IOException exception) {
            // The request cannot be authenticated while Auth is unavailable.
        }
        throw new ProfileRequestException(HttpStatus.SERVICE_UNAVAILABLE, "SESSION_UNAVAILABLE");
    }
}
