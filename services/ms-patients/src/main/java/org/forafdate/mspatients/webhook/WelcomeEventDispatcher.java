package org.forafdate.mspatients.webhook;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.forafdate.mspatients.model.WelcomeEventAttempt;
import org.forafdate.mspatients.repository.WelcomeEventOutbox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
@ConditionalOnProperty(name = "patients.webhook.enabled", havingValue = "true")
public class WelcomeEventDispatcher {

    private static final Logger log = LoggerFactory.getLogger(WelcomeEventDispatcher.class);
    private static final int MAX_ATTEMPTS = 4;
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(5);

    private final WelcomeEventOutbox outbox;
    private final HttpClient client = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(2))
            .build();
    private final HttpRequest.Builder request;

    public WelcomeEventDispatcher(WelcomeEventOutbox outbox,
            @Value("${patients.webhook.url}") URI url,
            @Value("${patients.webhook.token}") String token) {
        if (url == null || url.getHost() == null || url.getUserInfo() != null
                || !("https".equalsIgnoreCase(url.getScheme()) || "http".equalsIgnoreCase(url.getScheme()))
                || token.isBlank()) {
            throw new IllegalArgumentException("Webhook delivery requires an HTTP(S) URL and a bearer token");
        }
        this.outbox = outbox;
        this.request = HttpRequest.newBuilder(url)
                .timeout(REQUEST_TIMEOUT)
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + token);
    }

    @Scheduled(fixedDelay = 1000)
    public void deliverNext() {
        outbox.expireExhaustedClaims(MAX_ATTEMPTS);
        outbox.claim(MAX_ATTEMPTS).ifPresent(this::deliver);
    }

    private void deliver(WelcomeEventAttempt attempt) {
        int status;
        try {
            HttpRequest post = request.copy().POST(HttpRequest.BodyPublishers.ofString(attempt.body())).build();
            var response = client.send(post, HttpResponse.BodyHandlers.ofInputStream());
            status = response.statusCode();
            closeResponse(response);
        } catch (IOException exception) {
            log.warn("Webhook request failed for event {} on attempt {}", attempt.eventId(), attempt.attemptCount());
            outbox.finish(attempt, false, attempt.attemptCount() < MAX_ATTEMPTS);
            return;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return;
        }

        boolean acknowledged = status >= 200 && status < 300;
        boolean retryable = status == 408 || status == 429 || (status >= 500 && status < 600);
        if (!acknowledged) {
            log.warn("Webhook returned HTTP {} for event {} on attempt {}",
                    status, attempt.eventId(), attempt.attemptCount());
        }
        outbox.finish(attempt, acknowledged, retryable && attempt.attemptCount() < MAX_ATTEMPTS);
    }

    private void closeResponse(HttpResponse<java.io.InputStream> response) {
        try {
            response.body().close();
        } catch (IOException exception) {
            // The HTTP status already determines acknowledgment.
        }
    }
}
