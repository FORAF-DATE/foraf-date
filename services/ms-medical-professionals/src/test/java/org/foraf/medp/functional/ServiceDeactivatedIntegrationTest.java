package org.foraf.medp.functional;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;

// Its own queue: the other test contexts stay alive and would take the event from the shared one.
@TestPropertySource(properties = {"medp.schedule-events.enabled=true",
        "medp.messaging.catalog-events-queue=medp.catalog-events.deactivation-test"})
// Closed afterwards, so that it stops storing events for the tests that follow.
@DirtiesContext
class ServiceDeactivatedIntegrationTest extends AbstractApiIntegrationTest {

    @Autowired
    private RabbitTemplate rabbit;
    @Autowired
    private JdbcClient client;

    /** No Kafka runs here: an event left pending would keep the shared outbox from draining. */
    @AfterEach
    void discardTheStoredEvents() {
        client.sql("DELETE FROM event_outbox WHERE payload::text LIKE '%ServiceDeactivated%'").update();
    }

    @Test
    void passesADeactivatedServiceOnToTheAppointments() throws Exception {
        String serviceId = UUID.randomUUID().toString();

        rabbit.convertAndSend("ophthalmology.catalog.events", "catalog.service.status-changed",
                Map.of("service", Map.of("id", serviceId, "active", false)));

        long deadline = System.currentTimeMillis() + 15_000;
        while (stored(serviceId) == 0 && System.currentTimeMillis() < deadline) {
            Thread.sleep(100);
        }
        assertTrue(stored(serviceId) > 0, "the event was not stored for the appointments");
    }

    private int stored(String serviceId) {
        return client.sql("SELECT count(*) FROM event_outbox WHERE payload::text LIKE :id")
                .param("id", "%" + serviceId + "%").query(Integer.class).single();
    }
}
