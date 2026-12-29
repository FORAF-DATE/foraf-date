package org.foraf.appt.infrastructure.client;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.foraf.appt.application.port.PaymentService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class PaymentsClient implements PaymentService {

    private final RestClient client;

    public PaymentsClient(@Value("${appt.payments.base-url}") String baseUrl) {
        // Its health is public: no secret is sent.
        this.client = PlatformClient.create(baseUrl, "");
    }

    /** A single lost answer is retried; after repeated failures the open circuit answers at once. */
    @Override
    @Retry(name = "payments", fallbackMethod = "unavailable")
    @CircuitBreaker(name = "payments")
    public boolean available() {
        client.get().uri("/actuator/health").retrieve().toBodilessEntity();
        return true;
    }

    boolean unavailable(Throwable failure) {
        return false;
    }
}
