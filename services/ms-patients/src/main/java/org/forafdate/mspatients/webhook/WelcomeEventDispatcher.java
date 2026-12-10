package org.forafdate.mspatients.webhook;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;
import org.forafdate.mspatients.model.WelcomeEventAttempt;
import org.forafdate.mspatients.repository.WelcomeEventOutbox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import com.fasterxml.jackson.core.JacksonException;
import com.fasterxml.jackson.databind.ObjectMapper;

@Component
@EnableScheduling
@ConditionalOnProperty(name = "patients.webhook.enabled", havingValue = "true")
public class WelcomeEventDispatcher {

    private static final Logger log = LoggerFactory.getLogger(WelcomeEventDispatcher.class);
    private static final long INITIAL_RETRY_DELAY_SECONDS = 5;
    private static final long MAX_RETRY_DELAY_SECONDS = 60;
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(5);

    private final WelcomeEventOutbox outbox;
    private final ObjectMapper objectMapper;
    private final HttpClient client = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(2))
            .build();
    private final HttpRequest.Builder request;

    public WelcomeEventDispatcher(WelcomeEventOutbox outbox, ObjectMapper objectMapper,
            @Value("${patients.webhook.url}") URI url,
            @Value("${patients.webhook.token}") String token) {
        if (url == null || url.getHost() == null || url.getUserInfo() != null
                || !("https".equalsIgnoreCase(url.getScheme()) || "http".equalsIgnoreCase(url.getScheme()))
                || token.isBlank()) {
            throw new IllegalArgumentException("Webhook delivery requires an HTTP(S) URL and a bearer token");
        }
        this.outbox = outbox;
        this.objectMapper = objectMapper;
        this.request = HttpRequest.newBuilder(url)
                .timeout(REQUEST_TIMEOUT)
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + token);
    }

    @Scheduled(fixedDelay = 1000)
    public void deliverNext() {
        outbox.claim().ifPresent(this::deliver);
    }

    private void deliver(WelcomeEventAttempt attempt) {
        HttpResponse<String> response;
        try {
            HttpRequest post = request.copy().POST(HttpRequest.BodyPublishers.ofString(attempt.body())).build();
            response = client.send(post, HttpResponse.BodyHandlers.ofString());
        } catch (IOException exception) {
            retry(attempt, "request failed");
            return;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            log.warn("Webhook request interrupted for event {}; the outbox lease will expire for retry",
                    attempt.eventId());
            return;
        }

        if (isAcknowledged(response, attempt.eventId())) {
            outbox.acknowledge(attempt);
            return;
        }

        log.warn("Webhook did not confirm delivery for event {} on attempt {} (HTTP {})",
                attempt.eventId(), attempt.attemptCount(), response.statusCode());
        retry(attempt, "delivery was not acknowledged");
    }

    private boolean isAcknowledged(HttpResponse<String> response, UUID eventId) {
        int status = response.statusCode();
        if (status < 200 || status >= 300) {
            return false;
        }
        try {
            var acknowledgment = objectMapper.readTree(response.body());
            return acknowledgment != null
                    && eventId.toString().equals(acknowledgment.path("eventId").asText())
                    && "SENT".equals(acknowledgment.path("status").asText());
        } catch (JacksonException exception) {
            log.warn("Webhook returned an invalid delivery acknowledgment for event {}", eventId);
            return false;
        }
    }

    private void retry(WelcomeEventAttempt attempt, String reason) {
        long delaySeconds = retryDelaySeconds(attempt.attemptCount());
        outbox.retry(attempt, delaySeconds);
        log.warn("Webhook {} for event {}; retrying in {} seconds (attempt {})",
                reason, attempt.eventId(), delaySeconds, attempt.attemptCount());
    }

    private static long retryDelaySeconds(int attemptCount) {
        int shift = Math.min(Math.max(attemptCount - 1, 0), 10);
        return Math.min(MAX_RETRY_DELAY_SECONDS, INITIAL_RETRY_DELAY_SECONDS << shift);
    }
}
