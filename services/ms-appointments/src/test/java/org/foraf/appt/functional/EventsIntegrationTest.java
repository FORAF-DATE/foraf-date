package org.foraf.appt.functional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
import org.foraf.appt.infrastructure.scheduling.NoShowJob;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.kafka.core.KafkaTemplate;

class EventsIntegrationTest extends AbstractApiIntegrationTest {

    @Autowired
    private NoShowJob noShows;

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
        assertEquals("PATIENT", events.get(1).path("cause").asText());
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
    void flagsTheAppointmentsLeftOutsideTheNewHours() throws Exception {
        confirmed(slotIn(Duration.ofDays(3)));

        send("HoursChanged", Map.of("specialistId", specialistId, "windows", java.util.List.of()));

        await(() -> get("/flagged", receptionist).body().size() == 1);
    }

    @Test
    void flagsTheAppointmentsOfAServiceTheSpecialistNoLongerPerforms() throws Exception {
        confirmed(slotIn(Duration.ofDays(3)));

        send("ServicesChanged", Map.of("specialistId", specialistId, "serviceIds", java.util.List.of()));

        await(() -> get("/flagged", receptionist).body().size() == 1);
    }

    @Test
    void cancelsTheAppointmentsOfADeactivatedService() throws Exception {
        UUID id = confirmed(slotIn(Duration.ofDays(3)));
        UUID service = jdbc.queryForObject("SELECT service_id FROM appointments WHERE id = ?", UUID.class, id);

        send("ServiceDeactivated", Map.of("serviceId", service));

        await(() -> "CANCELLED".equals(statusOf(id)));
        assertEquals("SERVICE_DEACTIVATED", get("/" + id, patient).text("clinicCancellation"));
        var events = published(id, 2);
        assertEquals("CLINIC", events.get(events.size() - 1).path("cause").asText());
    }

    @Test
    void cancelsTheAppointmentsWhenNobodyElseAttendsTheService() throws Exception {
        UUID id = confirmed(slotIn(Duration.ofDays(3)));

        send("SpecialistDeactivated", Map.of("specialistId", specialistId));

        await(() -> "CANCELLED".equals(statusOf(id)));
        assertEquals("NO_SPECIALIST", get("/" + id, patient).text("clinicCancellation"));
    }

    @Test
    void flagsTheAppointmentsWhenAnotherSpecialistAttendsTheService() throws Exception {
        UUID id = confirmed(slotIn(Duration.ofDays(3)));
        UUID service = jdbc.queryForObject("SELECT service_id FROM appointments WHERE id = ?", UUID.class, id);
        PLATFORM.attends(UUID.randomUUID(), service);

        send("SpecialistDeactivated", Map.of("specialistId", specialistId));

        await(() -> get("/flagged", receptionist).body().size() == 1);
        assertEquals("CONFIRMED", statusOf(id));
    }

    @Test
    void leavesAsTheyAreTheNotAttendedOnesOfADeactivatedSpecialist() throws Exception {
        UUID missed = confirmed(slotIn(Duration.ofDays(3)));
        jdbc.update("UPDATE appointments SET status = 'NOT_ATTENDED' WHERE id = ?", missed);
        UUID pending = confirmed(slotIn(Duration.ofDays(4)));
        UUID service = jdbc.queryForObject("SELECT service_id FROM appointments WHERE id = ?", UUID.class, missed);
        PLATFORM.attends(UUID.randomUUID(), service);

        send("SpecialistDeactivated", Map.of("specialistId", specialistId));

        await(() -> jdbc.queryForObject("SELECT needs_reschedule FROM appointments WHERE id = ?", Boolean.class,
                pending));
        assertEquals("NOT_ATTENDED", statusOf(missed));
    }

    private void send(String type, Map<String, Object> fields) throws Exception {
        var event = new java.util.HashMap<String, Object>(fields);
        event.put("eventId", UUID.randomUUID());
        event.put("type", type);
        kafka.send("medp.schedule.events", objectMapper.writeValueAsString(event)).get();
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

    @Test
    void appliesEachPaymentEventOnceAndConfirmsTheHeldAppointment() throws Exception {
        UUID id = held(slotIn(Duration.ofDays(3)));
        assertEquals(401, payability(id, null).status());
        assertEquals(401, payability(id, "wrong").status());
        assertTrue(payability(id, INTERNAL_SECRET).body().path("payable").asBoolean());

        UUID paid = UUID.randomUUID();
        pay(paid, id, "PAID");
        await(() -> "CONFIRMED".equals(payability(id, INTERNAL_SECRET).text("status")));
        assertEquals("PAID", payability(id, INTERNAL_SECRET).text("paymentStatus"));
        assertFalse(payability(id, INTERNAL_SECRET).body().path("payable").asBoolean());
        assertEquals("AppointmentConfirmed", published(id, 1).get(0).path("type").asText());

        pay(paid, id, "REFUNDED");
        UUID other = confirmed(slotIn(Duration.ofDays(4)));
        pay(UUID.randomUUID(), other, "PAID");
        await(() -> "PAID".equals(payability(other, INTERNAL_SECRET).text("paymentStatus")));
        assertEquals("PAID", payability(id, INTERNAL_SECRET).text("paymentStatus"));
    }

    @Test
    void asksToReturnAPaymentThatArrivesAfterTheSlotWasReleased() throws Exception {
        UUID id = held(slotIn(Duration.ofDays(3)));
        jdbc.update("UPDATE appointments SET hold_expires_at = now() - interval '1 second' WHERE id = ?", id);

        pay(UUID.randomUUID(), id, "PAID");

        assertEquals("AppointmentPaymentNotApplied", published(id, 1).get(0).path("type").asText());
    }

    @Test
    void publishesAnAppointmentThePatientDidNotAttend() throws Exception {
        UUID id = confirmed(slotIn(Duration.ofDays(3)));
        jdbc.update("UPDATE appointments SET start_at = now() - interval '1 hour', "
                + "end_at = now() - interval '30 minutes' WHERE id = ?", id);
        noShows.closeMissed();

        assertEquals("AppointmentNoShow", published(id, 2).get(1).path("type").asText());
    }

    private UUID held(Instant startAt) throws Exception {
        return hold(patient, null, startAt).id();
    }

    private void pay(UUID eventId, UUID appointmentId, String status) throws Exception {
        kafka.send("payments.events", appointmentId.toString(), objectMapper.writeValueAsString(Map.of(
                "eventId", eventId, "type", "PaymentApproved", "appointmentId", appointmentId, "status", status))).get();
    }

    private Answer payability(UUID id, String secret) throws Exception {
        var request = request(HttpMethod.GET, "/internal/v1/appointments/" + id + "/payability", null);
        return call(secret == null ? request : request.header("X-Internal-Secret", secret));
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
