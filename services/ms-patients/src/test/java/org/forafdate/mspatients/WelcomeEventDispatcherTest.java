package org.forafdate.mspatients;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.forafdate.mspatients.repository.PatientProfileRepository;
import org.forafdate.mspatients.model.PatientProfile;
import org.forafdate.mspatients.repository.WelcomeEventOutbox;
import org.forafdate.mspatients.testsupport.TestJwtKeys;
import org.forafdate.mspatients.webhook.WelcomeEventDispatcher;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.JsonExpectationsHelper;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = {"server.port=0", "patients.webhook.enabled=false"})
@Testcontainers
class WelcomeEventDispatcherTest {

    @org.springframework.test.context.bean.override.mockito.MockitoBean
    private org.forafdate.mspatients.service.PatientSessionStatus sessionStatus;

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void configureDatasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        TestJwtKeys.register(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PatientProfileRepository profiles;

    @Autowired
    private WelcomeEventOutbox outbox;

    @Test
    void retriesWithTheStoredEventIdAndRecordsOnlyWebhookAcknowledgment() throws Exception {
        UUID eventId = createEvent("0100000017");
        var status = new AtomicInteger(503);
        var received = new ConcurrentLinkedQueue<Request>();
        HttpServer server = startWebhook(status, received);
        try {
            var dispatcher = dispatcher(server);
            dispatcher.deliverNext();
            assertState(eventId, "PENDING", 1);
            assertNull(jdbc.queryForObject(
                    "SELECT acknowledged_at FROM outbox WHERE event_id = ?", Object.class, eventId));
            dispatcher.deliverNext();
            assertEquals(1, received.size());

            makeDue(eventId);
            status.set(202);
            dispatcher.deliverNext();
            dispatcher.deliverNext();
            assertState(eventId, "ACKNOWLEDGED", 2);
            assertTrue(jdbc.queryForObject("""
                    SELECT acknowledged_at IS NOT NULL AND next_attempt_at IS NULL
                    FROM outbox WHERE event_id = ?
                    """, Boolean.class, eventId));

            List<Request> requests = new ArrayList<>(received);
            assertEquals(2, requests.size());
            assertEquals(requests.get(0), requests.get(1));
            assertEquals("POST", requests.getFirst().method());
            assertEquals("Bearer test-token", requests.getFirst().authorization());
            assertEquals("application/json", requests.getFirst().contentType());
            assertNull(requests.getFirst().upgrade());
            assertNull(requests.getFirst().http2Settings());
            new JsonExpectationsHelper().assertJsonEqual("""
                    {"eventId":"%s","name":"Test Patient","contactEmail":"ana@gmail.com"}
                    """.formatted(eventId), requests.getFirst().body(), true);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void stopsAtFourAttemptsAndDoesNotRetryAuthenticationFailures() throws Exception {
        UUID exhausted = createEvent("0100000025");
        var status = new AtomicInteger(429);
        var received = new ConcurrentLinkedQueue<Request>();
        HttpServer server = startWebhook(status, received);
        try {
            var dispatcher = dispatcher(server);
            for (int attempt = 1; attempt <= 4; attempt++) {
                makeDue(exhausted);
                dispatcher.deliverNext();
                assertState(exhausted, attempt < 4 ? "PENDING" : "FAILED", attempt);
            }
            dispatcher.deliverNext();
            assertEquals(4, received.size());

            UUID rejected = createEvent("0100000033");
            status.set(401);
            dispatcher.deliverNext();
            dispatcher.deliverNext();
            assertState(rejected, "FAILED", 1);
            assertEquals(5, received.size());
            assertEquals(0, jdbc.queryForObject("""
                    SELECT count(*) FROM outbox
                    WHERE event_id IN (?, ?) AND (acknowledged_at IS NOT NULL OR next_attempt_at IS NOT NULL)
                    """, Integer.class, exhausted, rejected));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void timesOutWaitingForWebhookResponseAndSchedulesRetry() throws Exception {
        UUID eventId = createEvent("0100000041");
        var received = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/webhook", exchange -> {
            try (exchange) {
                exchange.getRequestBody().readAllBytes();
                received.countDown();
                release.await(15, TimeUnit.SECONDS);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
        });
        server.start();
        try {
            assertTimeout(Duration.ofSeconds(10), dispatcher(server)::deliverNext);
            assertEquals(0, received.getCount());
            assertState(eventId, "PENDING", 1);
            assertTrue(jdbc.queryForObject("""
                    SELECT acknowledged_at IS NULL AND next_attempt_at > now()
                    FROM outbox WHERE event_id = ?
                    """, Boolean.class, eventId));
        } finally {
            release.countDown();
            server.stop(0);
            jdbc.update("DELETE FROM outbox WHERE event_id = ?", eventId);
        }
    }

    private UUID createEvent(String identificationNumber) {
        UUID profileId = UUID.randomUUID();
        profiles.insertWithWelcomeEvent(UUID.randomUUID(), new PatientProfile(profileId, "Test Patient",
                identificationNumber, LocalDate.of(1990, 1, 1), "+593900000000", "ana@gmail.com", null));
        return jdbc.queryForObject("SELECT event_id FROM outbox WHERE patient_profile_id = ?", UUID.class, profileId);
    }

    private void makeDue(UUID eventId) {
        jdbc.update("UPDATE outbox SET next_attempt_at = now() WHERE event_id = ?", eventId);
    }

    private void assertState(UUID eventId, String status, int attempts) {
        assertEquals(status, jdbc.queryForObject("SELECT status FROM outbox WHERE event_id = ?", String.class, eventId));
        assertEquals(attempts, jdbc.queryForObject(
                "SELECT attempt_count FROM outbox WHERE event_id = ?", Integer.class, eventId));
    }

    private WelcomeEventDispatcher dispatcher(HttpServer server) {
        return new WelcomeEventDispatcher(outbox,
                URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/webhook"), "test-token");
    }

    private static HttpServer startWebhook(AtomicInteger status, ConcurrentLinkedQueue<Request> received)
            throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/webhook", exchange -> {
            try (exchange) {
                received.add(new Request(exchange.getRequestMethod(),
                        exchange.getRequestHeaders().getFirst("Authorization"),
                        exchange.getRequestHeaders().getFirst("Content-Type"),
                        exchange.getRequestHeaders().getFirst("Upgrade"),
                        exchange.getRequestHeaders().getFirst("HTTP2-Settings"),
                        new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
                exchange.sendResponseHeaders(status.get(), -1);
            }
        });
        server.start();
        return server;
    }

    private record Request(String method, String authorization, String contentType, String upgrade,
                           String http2Settings, String body) {
    }
}
