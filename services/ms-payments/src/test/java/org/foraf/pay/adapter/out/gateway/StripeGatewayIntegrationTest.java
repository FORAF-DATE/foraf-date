package org.foraf.pay.adapter.out.gateway;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.foraf.pay.application.port.GatewayRejectedException;
import org.foraf.pay.application.port.GatewayUnavailableException;
import org.foraf.pay.application.port.PaymentGateway.State;
import org.foraf.pay.domain.Payment;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The adapter against a local stand-in for Stripe's API; nothing leaves the machine. */
class StripeGatewayIntegrationTest {

    private static HttpServer server;
    private static StripeGateway gateway;

    @BeforeAll
    static void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            int status = 200;
            String body;
            if (path.endsWith("/pi_done/cancel")) {
                status = 400;
                body = "{\"error\":{\"type\":\"invalid_request_error\"}}";
            } else if (path.endsWith("/pi_done")) {
                body = intent("pi_done", "succeeded");
            } else if (path.endsWith("/pi_down")) {
                status = 500;
                body = "{\"error\":{\"type\":\"api_error\"}}";
            } else if (path.endsWith("/pi_missing")) {
                status = 404;
                body = "{\"error\":{\"type\":\"invalid_request_error\"}}";
            } else if (path.endsWith("/refunds")) {
                body = "{\"id\":\"re_1\",\"object\":\"refund\",\"status\":\"succeeded\"}";
            } else {
                body = intent("pi_new", "requires_payment_method");
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        gateway = new StripeGateway(new ObjectMapper(), "sk_test_local", "whsec_local",
                "http://127.0.0.1:" + server.getAddress().getPort(), Duration.ofSeconds(5));
    }

    @AfterAll
    static void stop() {
        server.stop(0);
    }

    @Test
    void opensAnAttemptAndReadsItsState() {
        Payment payment = Payment.online(UUID.randomUUID(), UUID.randomUUID(), 1500, "USD", UUID.randomUUID(),
                Instant.now());

        assertEquals("pi_new", gateway.open(payment).reference());
        assertEquals("pi_new_secret", gateway.open(payment).clientSecret());
        assertEquals(State.OPEN, gateway.state("pi_new"));
    }

    @Test
    void cancellingAChargedAttemptSaysItSucceeded() {
        assertEquals(State.SUCCEEDED, gateway.cancel("pi_done"));
    }

    @Test
    void tellsAnOutageFromARefusal() {
        assertThrows(GatewayUnavailableException.class, () -> gateway.state("pi_down"));
        assertThrows(GatewayRejectedException.class, () -> gateway.state("pi_missing"));
    }

    @Test
    void refundsAPayment() {
        Payment payment = Payment.online(UUID.randomUUID(), UUID.randomUUID(), 1500, "USD", UUID.randomUUID(),
                Instant.now()).withProviderPaymentId("pi_new", Instant.now());

        assertEquals(true, gateway.refund(payment));
    }

    @Test
    void refusesALiveKey() {
        assertThrows(IllegalStateException.class, () -> new StripeGateway(new ObjectMapper(), "sk_live_x", "", "",
                Duration.ofSeconds(1)));
    }

    private static String intent(String id, String status) {
        return "{\"id\":\"" + id + "\",\"object\":\"payment_intent\",\"status\":\"" + status
                + "\",\"client_secret\":\"" + id + "_secret\"}";
    }
}
