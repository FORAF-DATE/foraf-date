package org.foraf.appt.functional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.foraf.appt.testsupport.PlatformStub.Dependency;
import org.foraf.appt.testsupport.TestJwtKeys;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

class BookingApiIntegrationTest extends AbstractApiIntegrationTest {

    private static final Duration DAYS_AHEAD = Duration.ofDays(3);

    @Test
    void listsSpecialistsAndFreeSlots() throws Exception {
        Instant start = slotIn(DAYS_AHEAD);
        Answer specialists = get("/specialists?serviceId=" + serviceId, patient);
        assertEquals(200, specialists.status());
        assertEquals(specialistId.toString(), specialists.body().get(0).path("id").asText());

        String availability = "/availability?specialistId=" + specialistId + "&serviceId=" + serviceId
                + "&from=" + clinicDate(start) + "&to=" + clinicDate(start);
        assertEquals(start.toString(), get(availability, patient).body().get(0).path("start").asText());
        assertEquals(201, hold(patient, null, start).status());
        assertEquals(0, get(availability, patient).body().size());
    }

    @Test
    void holdsOnceForTheSameIdempotencyKey() throws Exception {
        Instant start = slotIn(DAYS_AHEAD);
        Answer first = call(holdRequest(patient, null, start, "key-1"));
        Answer repeated = call(holdRequest(patient, null, start, "key-1"));
        assertEquals(201, first.status());
        assertEquals("HELD", first.text("status"));
        assertEquals(200, repeated.status());
        assertEquals(first.id(), repeated.id());

        Answer other = call(holdRequest(patient, null, slotIn(Duration.ofDays(4)), "key-1"));
        assertEquals(422, other.status());
    }

    @Test
    void confirmsAndShowsTheAppointmentToItsPatient() throws Exception {
        UUID id = hold(patient, null, slotIn(DAYS_AHEAD)).id();
        Answer confirmed = post("/" + id + "/confirm", patient, null);
        assertEquals(200, confirmed.status());
        assertEquals("CONFIRMED", confirmed.text("status"));
        assertEquals("Dr. Vega", confirmed.text("specialistName"));
        assertEquals("Eye exam", confirmed.text("serviceName"));
        assertEquals(200, post("/" + id + "/confirm", patient, null).status());

        Answer mine = get("/me", patient);
        assertEquals(1, mine.body().size());
        assertTrue(mine.body().get(0).path("checkInToken").isNull());
        assertFalse(get("/" + id, patient).body().path("checkInToken").isNull());

        assertEquals(404, get("/" + id, TestJwtKeys.token("PATIENT")).status());
    }

    @Test
    void saysWhileHoldingWhetherTheAppointmentCanStillBeChanged() throws Exception {
        Answer held = hold(patient, null, slotIn(DAYS_AHEAD));

        assertEquals(false, held.body().get("deadlinePassed").asBoolean());
        assertEquals(24, held.body().get("changeDeadlineHours").asInt());
    }

    @Test
    void releasesAHold() throws Exception {
        Instant start = slotIn(DAYS_AHEAD);
        UUID id = hold(patient, null, start).id();
        assertEquals(204, send(HttpMethod.DELETE, "/holds/" + id, patient, null).status());
        assertEquals("CANCELLED", statusOf(id));
        assertEquals(409, send(HttpMethod.DELETE, "/holds/" + id, patient, null).status());
        assertEquals(409, post("/" + id + "/confirm", patient, null).status());
    }

    @Test
    void anExpiredHoldIsNotConfirmed() throws Exception {
        UUID id = hold(patient, null, slotIn(DAYS_AHEAD)).id();
        jdbc.update("UPDATE appointments SET hold_expires_at = now() - interval '1 second' WHERE id = ?", id);
        assertEquals(422, post("/" + id + "/confirm", patient, null).status());
    }

    @Test
    void reschedulesUpToTheLimit() throws Exception {
        UUID id = confirmed(slotIn(DAYS_AHEAD));
        for (int day = 4; day <= 5; day++) {
            Instant next = slotIn(Duration.ofDays(day));
            Answer moved = send(HttpMethod.PATCH, "/" + id + "/schedule", patient, Map.of("startAt", next.toString()));
            assertEquals(200, moved.status());
            assertEquals(next.toString(), moved.text("startAt"));
        }
        Answer refused = send(HttpMethod.PATCH, "/" + id + "/schedule", patient,
                Map.of("startAt", slotIn(Duration.ofDays(6)).toString()));
        assertEquals(422, refused.status());
        assertEquals("MAX_RESCHEDULES", refused.text("code"));
    }

    @Test
    void afterTheDeadlineOnlyAnAdministratorCancelsWithAReason() throws Exception {
        UUID id = confirmed(slotIn(Duration.ofHours(5)));
        Answer refused = post("/" + id + "/cancel", patient, null);
        assertEquals(422, refused.status());
        assertEquals("DEADLINE_PASSED", refused.text("code"));
        assertEquals(422, post("/" + id + "/cancel", administrator, null).status());

        Answer cancelled = post("/" + id + "/cancel", administrator, Map.of("reason", "Emergency"));
        assertEquals(200, cancelled.status());
        assertEquals("CANCELLED", cancelled.text("status"));
    }

    @Test
    void doesNotOfferTheTimesThePatientAlreadyHas() throws Exception {
        Instant start = slotIn(DAYS_AHEAD);
        UUID id = confirmed(start);
        UUID other = UUID.randomUUID();
        PLATFORM.attends(other, serviceId);
        PLATFORM.offers(other, start);
        String day = LocalDate.ofInstant(start, ZoneId.of("America/Guayaquil")).toString();
        String path = "/availability?specialistId=" + other + "&serviceId=" + serviceId + "&from=" + day + "&to=" + day;

        assertEquals(0, get(path, patient).body().size());
        assertEquals(0, get(path + "&patientId=" + patientId, receptionist).body().size());
        // Staff with no patient chosen, and the appointment being moved, still see the time.
        assertEquals(1, get(path, receptionist).body().size());
        assertEquals(1, get(path + "&appointmentId=" + id, patient).body().size());
    }

    @Test
    void refusesATimeThatIsTaken() throws Exception {
        Instant start = slotIn(DAYS_AHEAD);
        assertEquals(201, hold(patient, null, start).status());

        Answer taken = hold(TestJwtKeys.token("PATIENT"), null, start);
        assertEquals(409, taken.status());
        assertEquals("SLOT_TAKEN", taken.text("code"));

        Answer second = hold(patient, null, slotIn(Duration.ofDays(4)));
        assertEquals(409, second.status());
        assertEquals("ALREADY_HOLDING", second.text("code"));
    }

    @Test
    void onlyOneOfManyConcurrentBookingsGetsTheSlot() throws Exception {
        Instant start = slotIn(DAYS_AHEAD);
        List<Callable<Integer>> attempts = new ArrayList<>();
        for (int attempt = 0; attempt < 8; attempt++) {
            String other = TestJwtKeys.token("PATIENT");
            attempts.add(() -> hold(other, null, start).status());
        }
        try (var executor = Executors.newFixedThreadPool(8)) {
            List<Integer> statuses = new ArrayList<>();
            for (var result : executor.invokeAll(attempts)) {
                statuses.add(result.get());
            }
            assertEquals(1, statuses.stream().filter(status -> status == 201).count(), statuses.toString());
            assertEquals(7, statuses.stream().filter(status -> status == 409).count(), statuses.toString());
        }
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM appointments", Integer.class));
    }

    @Test
    void staffSearchesPatientsAndBooksForThem() throws Exception {
        Answer found = get("/patients?term=Ana", receptionist);
        assertEquals(200, found.status());
        assertEquals("Ana Perez", found.body().get(0).path("fullName").asText());
        assertEquals(400, get("/patients?term=An", receptionist).status());
        assertEquals(403, get("/patients?term=Ana", patient).status());
        assertEquals(201, hold(receptionist, patientId, slotIn(Duration.ofMinutes(20))).status());
    }

    @Test
    void refusesInvalidRequests() throws Exception {
        Instant start = slotIn(DAYS_AHEAD);
        assertEquals(400, call(request(HttpMethod.POST, API + "/holds", patient)
                .contentType("application/json").content("{}")).status());
        assertEquals(400, call(holdRequest(patient, null, start, " ")).status());
        assertEquals(400, hold(receptionist, null, start).status());
        assertEquals(400, get("/availability?specialistId=" + specialistId + "&serviceId=" + serviceId
                + "&from=2027-01-01&to=2027-03-01", patient).status());
        assertEquals(403, hold(patient, UUID.randomUUID(), start).status());
        assertEquals(404, get("/specialists?serviceId=" + UUID.randomUUID(), patient).status());
        assertEquals(404, get("/" + UUID.randomUUID(), patient).status());

        assertEquals(409, hold(patient, null, start.plusSeconds(60)).status());
        assertEquals(422, hold(patient, null, slotIn(Duration.ofMinutes(20))).status());
        PLATFORM.withoutProfile(patientId);
        assertEquals(422, hold(patient, null, start).status());
    }

    @Test
    void requiresAValidSessionAndRole() throws Exception {
        String path = "/me";
        assertEquals(401, get(path, null).status());
        assertEquals(401, get(path, TestJwtKeys.expiredToken("PATIENT")).status());
        assertEquals(401, get(path, TestJwtKeys.tokenSignedWithAnotherKey("PATIENT")).status());
        assertEquals(401, get(path, TestJwtKeys.wrongAudienceToken("PATIENT")).status());
        assertEquals(403, get(path, receptionist).status());
        assertEquals(403, get("/specialists?serviceId=" + serviceId, ophthalmologist).status());
        assertEquals(200, call(request(HttpMethod.GET, "/actuator/health", null)).status());
    }

    @Test
    void answersUnavailableWhenADependencyFails() throws Exception {
        Instant start = slotIn(DAYS_AHEAD);
        PLATFORM.fail(Dependency.CATALOG);
        assertEquals(503, get("/specialists?serviceId=" + serviceId, patient).status());

        PLATFORM.reset();
        PLATFORM.attends(specialistId, serviceId);
        PLATFORM.fail(Dependency.MEDP);
        assertEquals(503, hold(patient, null, start).status());

        PLATFORM.reset();
        PLATFORM.fail(Dependency.PATIENTS);
        assertEquals(503, get("/patients?term=Ana", receptionist).status());

        PLATFORM.reset();
        PLATFORM.fail(Dependency.AUTH);
        assertEquals(503, get("/me", patient).status());
    }
}
