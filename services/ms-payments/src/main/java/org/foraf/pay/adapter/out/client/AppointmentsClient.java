package org.foraf.pay.adapter.out.client;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.foraf.pay.application.port.Appointments;
import org.foraf.pay.application.port.DependencyUnavailableException;
import org.foraf.pay.application.port.PaymentConflictException;
import org.foraf.pay.application.port.PaymentNotFoundException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/** The internal endpoints of MS-Appointments, opened by a shared secret. */
@Component
class AppointmentsClient implements Appointments {

    private static final String PATH = "/internal/v1/appointments/{id}";

    private final RestClient client;

    AppointmentsClient(@Value("${pay.appointments.base-url}") String baseUrl,
                       @Value("${pay.appointments.secret}") String secret) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1)).build());
        factory.setReadTimeout(Duration.ofSeconds(2));
        this.client = RestClient.builder().baseUrl(baseUrl).requestFactory(factory)
                .defaultHeader("X-Internal-Secret", secret)
                .build();
    }

    @Override
    @Retry(name = "appointments", fallbackMethod = "noPayability")
    @CircuitBreaker(name = "appointments")
    public Payability payability(UUID appointmentId) {
        return client.get().uri(PATH + "/payability", appointmentId).retrieve().body(Payability.class);
    }

    @Override
    @Retry(name = "appointments", fallbackMethod = "noDetails")
    @CircuitBreaker(name = "appointments")
    public Details details(UUID appointmentId) {
        Details details = client.get().uri(PATH + "/receipt-details", appointmentId).retrieve().body(Details.class);
        // A receipt is never changed, so it waits for both names.
        if (details == null || details.service() == null || details.specialist() == null) {
            throw new DependencyUnavailableException("The names of the appointment are not available");
        }
        return details;
    }

    Details noDetails(UUID appointmentId, Throwable failure) {
        throw translated(failure);
    }

    @Override
    @Retry(name = "appointments", fallbackMethod = "noExtension")
    @CircuitBreaker(name = "appointments")
    public void extendHold(UUID appointmentId, Extension reason) {
        client.post().uri(PATH + "/hold-extension", appointmentId).body(Map.of("reason", reason.name()))
                .retrieve().toBodilessEntity();
    }

    @Override
    @Retry(name = "appointments", fallbackMethod = "noRelease")
    @CircuitBreaker(name = "appointments")
    public void releaseHold(UUID appointmentId) {
        client.delete().uri(PATH + "/hold", appointmentId).retrieve().toBodilessEntity();
    }

    void noRelease(UUID appointmentId, Throwable failure) {
        throw translated(failure);
    }

    Payability noPayability(UUID appointmentId, Throwable failure) {
        throw translated(failure);
    }

    void noExtension(UUID appointmentId, Extension reason, Throwable failure) {
        throw translated(failure);
    }

    private static RuntimeException translated(Throwable failure) {
        if (failure instanceof HttpClientErrorException.NotFound) {
            return new PaymentNotFoundException("The appointment does not exist");
        }
        if (failure instanceof HttpClientErrorException.UnprocessableEntity
                || failure instanceof HttpClientErrorException.Conflict) {
            return new PaymentConflictException("The appointment is no longer held");
        }
        return new DependencyUnavailableException("Appointments are not available");
    }
}
