package org.forafdate.mspatients.webhook;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;
import org.forafdate.mspatients.model.WelcomeEventAttempt;
import org.forafdate.mspatients.repository.WelcomeEventOutbox;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WelcomeEventDispatcherUnitTest {

    private final WelcomeEventOutbox outbox = mock(WelcomeEventOutbox.class);

    @Test
    void refusesToStartWithoutAnHttpUrlAndAToken() {
        for (String url : new String[] {"ftp://example.org/hook", "/hook", "http://user:pass@example.org/hook"}) {
            assertThrows(IllegalArgumentException.class, () -> dispatcher(URI.create(url), "token"), url);
        }
        assertThrows(IllegalArgumentException.class, () -> dispatcher(URI.create("http://example.org"), " "));
    }

    @Test
    void retriesAnUnreachableWebhookWaitingLongerEachTimeUpToOneMinute() throws IOException {
        URI closed = webhookAnswering("");
        stopWebhook();
        long[][] attemptAndDelay = {{1, 5}, {2, 10}, {3, 20}, {5, 60}, {40, 60}};
        for (long[] expected : attemptAndDelay) {
            WelcomeEventAttempt attempt = claim((int) expected[0]);

            dispatcher(closed, "token").deliverNext();

            verify(outbox).retry(attempt, expected[1]);
        }
    }

    @Test
    void doesNotTakeASuccessStatusAsDeliveryWithoutAMatchingAcknowledgment() throws IOException {
        String[] bodies = {"not json", "{}", "{\"eventId\":\"" + UUID.randomUUID() + "\",\"status\":\"SENT\"}"};
        for (String body : bodies) {
            URI url = webhookAnswering(body);
            WelcomeEventAttempt attempt = claim(1);

            dispatcher(url, "token").deliverNext();
            stopWebhook();

            verify(outbox).retry(attempt, 5L);
        }
        verify(outbox, never()).acknowledge(any());
    }

    private HttpServer webhook;

    private URI webhookAnswering(String body) throws IOException {
        webhook = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        webhook.createContext("/", exchange -> {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length == 0 ? -1 : bytes.length);
            if (bytes.length > 0) {
                exchange.getResponseBody().write(bytes);
            }
            exchange.close();
        });
        webhook.start();
        return URI.create("http://localhost:" + webhook.getAddress().getPort() + "/hook");
    }

    private void stopWebhook() {
        webhook.stop(0);
    }

    private WelcomeEventAttempt claim(int attemptCount) {
        WelcomeEventAttempt attempt = new WelcomeEventAttempt(UUID.randomUUID(), attemptCount, "{}");
        when(outbox.claim()).thenReturn(Optional.of(attempt));
        return attempt;
    }

    private WelcomeEventDispatcher dispatcher(URI url, String token) {
        return new WelcomeEventDispatcher(outbox, new ObjectMapper(), url, token);
    }
}
