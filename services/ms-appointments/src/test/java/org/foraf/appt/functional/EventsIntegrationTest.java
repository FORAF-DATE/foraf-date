package org.foraf.appt.functional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.core.KafkaTemplate;

class EventsIntegrationTest extends AbstractApiIntegrationTest {

    @Autowired
    private KafkaTemplate<String, String> kafka;

    @Test
    void publishesTheChangesOfAnAppointmentWithoutPersonalData() throws Exception {
        UUID id = confirmed(slotIn(Duration.ofDays(3)));
        assertEquals(200, post("/" + id + "/cancel", patient, null).status());

        List<JsonNode> events = published(id, 2);
        assertEquals(List.of("AppointmentConfirmed", "AppointmentCancelled"),
                events.stream().map(event -> event.path("type").asText()).toList());
        assertEquals(patientId.toString(), events.get(0).path("patientId").asText());
        assertFalse(events.toString().contains("Ana Perez"));
    }

    @Test
    void flagsTheAppointmentsOfABlockedSchedule() throws Exception {
        Instant start = slotIn(Duration.ofDays(3));
        UUID id = confirmed(start);
        String event = objectMapper.writeValueAsString(Map.of("eventId", UUID.randomUUID(), "type", "ScheduleBlocked",
                "specialistId", specialistId, "startAt", start.toString(), "endAt",
                start.plusSeconds(1800).toString()));
        kafka.send("medp.schedule.events", event).get();
        await(() -> get("/flagged", receptionist).body().size() == 1);

        Answer flagged = get("/flagged", receptionist);
        assertEquals(id.toString(), flagged.body().get(0).path("id").asText());
        assertEquals("CONFIRMED", statusOf(id));
    }

    @Test
    void flagsTheAppointmentsOfADeactivatedDay() throws Exception {
        Instant start = slotIn(Duration.ofDays(3));
        UUID id = confirmed(start);
        String event = objectMapper.writeValueAsString(Map.of("eventId", UUID.randomUUID(), "type", "DaysDeactivated",
                "specialistId", specialistId, "days", List.of(clinicDate(start).getDayOfWeek().getValue())));
        kafka.send("medp.schedule.events", event).get();
        await(() -> get("/flagged", receptionist).body().size() == 1);

        assertEquals(id.toString(), get("/flagged", receptionist).body().get(0).path("id").asText());
    }

    @Test
    void releasesTheHoldsOfADeactivatedSpecialist() throws Exception {
        UUID id = hold(patient, null, slotIn(Duration.ofDays(3))).id();
        String event = objectMapper.writeValueAsString(Map.of("eventId", UUID.randomUUID(),
                "type", "SpecialistDeactivated", "specialistId", specialistId));
        kafka.send("medp.schedule.events", event).get();
        await(() -> "CANCELLED".equals(statusOf(id)));
    }

    private List<JsonNode> published(UUID appointmentId, int expected) throws Exception {
        Map<String, Object> config = Map.of(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, UUID.randomUUID().toString(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        List<JsonNode> events = new ArrayList<>();
        try (var consumer = new KafkaConsumer<>(config, new StringDeserializer(), new StringDeserializer())) {
            consumer.subscribe(List.of("appointments.events"));
            long deadline = System.currentTimeMillis() + 30_000;
            while (events.size() < expected && System.currentTimeMillis() < deadline) {
                for (var record : consumer.poll(Duration.ofMillis(500))) {
                    if (appointmentId.toString().equals(record.key())) {
                        events.add(objectMapper.readTree(record.value()));
                    }
                }
            }
        }
        return events;
    }

    private interface Condition {
        boolean holds() throws Exception;
    }

    private static void await(Condition condition) throws Exception {
        long deadline = System.currentTimeMillis() + 30_000;
        while (!condition.holds()) {
            if (System.currentTimeMillis() > deadline) {
                throw new AssertionError("The expected change did not happen in time");
            }
            Thread.sleep(200);
        }
    }
}
