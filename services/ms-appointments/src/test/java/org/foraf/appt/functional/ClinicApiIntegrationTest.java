package org.foraf.appt.functional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.foraf.appt.infrastructure.scheduling.NoShowJob;
import org.foraf.appt.testsupport.TestJwtKeys;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

class ClinicApiIntegrationTest extends AbstractApiIntegrationTest {

    private static final Duration SOON = Duration.ofMinutes(10);

    @Autowired
    private NoShowJob noShows;

    @Test
    void checksInAndRunsTheConsultation() throws Exception {
        UUID id = confirmed(slotIn(SOON));
        assertEquals(403, post("/" + id + "/check-in", patient, null).status());
        assertEquals("CHECKED_IN", post("/" + id + "/check-in", receptionist, null).text("status"));
        assertEquals(409, post("/" + id + "/check-in", receptionist, null).status());

        assertEquals(403, post("/" + id + "/start", receptionist, null).status());
        String otherDoctor = TestJwtKeys.token("OPHTHALMOLOGIST");
        PLATFORM.ownProfile(otherDoctor, UUID.randomUUID());
        assertEquals(404, post("/" + id + "/start", otherDoctor, null).status());
        assertEquals("IN_CONSULTATION", post("/" + id + "/start", ophthalmologist, null).text("status"));
        assertEquals("COMPLETED", post("/" + id + "/complete", ophthalmologist, null).text("status"));
    }

    @Test
    void checksInByTheCodeOfTheQr() throws Exception {
        UUID id = confirmed(slotIn(SOON));
        String token = get("/" + id, patient).text("checkInToken");
        assertEquals(404, post("/check-in", receptionist, Map.of("token", UUID.randomUUID())).status());
        assertEquals(400, post("/check-in", receptionist, Map.of()).status());
        assertEquals("CHECKED_IN", post("/check-in", receptionist, Map.of("token", token)).text("status"));

        assertEquals(400, post("/" + id + "/not-attended", receptionist, Map.of("reason", " ")).status());
        assertEquals("NOT_ATTENDED",
                post("/" + id + "/not-attended", receptionist, Map.of("reason", "Left")).text("status"));
    }

    @Test
    void refusesCheckInOutsideItsWindow() throws Exception {
        UUID id = confirmed(slotIn(Duration.ofDays(2)));
        assertEquals(422, post("/" + id + "/check-in", receptionist, null).status());
    }

    @Test
    void marksNoShowsThatCannotBeRecovered() throws Exception {
        UUID id = confirmed(slotIn(SOON));
        jdbc.update("UPDATE appointments SET start_at = now() - interval '1 hour', "
                + "end_at = now() - interval '30 minutes' WHERE id = ?", id);
        noShows.closeMissed();
        assertEquals("NO_SHOW", statusOf(id));

        assertEquals(409, post("/" + id + "/check-in", receptionist, null).status());
        assertEquals("NO_SHOW", statusOf(id));
    }

    @Test
    void closesWhoeverIsStillWaitingOnceTheDayIsOverAndLetsThemBeMoved() throws Exception {
        UUID id = confirmed(slotIn(SOON));
        post("/" + id + "/check-in", receptionist, null);
        noShows.closeMissed();
        assertEquals("CHECKED_IN", statusOf(id));
        jdbc.update("UPDATE appointments SET start_at = now() - interval '2 days', "
                + "end_at = now() - interval '2 days' + interval '30 minutes' WHERE id = ?", id);

        noShows.closeMissed();

        assertEquals("NOT_ATTENDED", statusOf(id));
        Instant next = slotIn(SOON.plusDays(1));
        Answer moved = call(request(HttpMethod.PATCH, API + "/" + id + "/schedule", patient)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("startAt", next.toString()))));
        assertEquals(200, moved.status());
        assertEquals("CONFIRMED", moved.text("status"));
        assertEquals(0, moved.body().get("rescheduleCount").asInt());
    }

    @Test
    void whoeverWasNotAttendedMayCancelAtAnyTimeOnTheClinicsAccount() throws Exception {
        UUID id = confirmed(slotIn(SOON));
        post("/" + id + "/check-in", receptionist, null);
        jdbc.update("UPDATE appointments SET start_at = now() - interval '2 days', "
                + "end_at = now() - interval '2 days' + interval '30 minutes' WHERE id = ?", id);
        noShows.closeMissed();

        assertEquals("CANCELLED", post("/" + id + "/cancel", patient, null).text("status"));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE payload::text LIKE ? "
                + "AND payload->>'type' = 'AppointmentCancelled' AND payload->>'cause' = 'CLINIC'", Integer.class,
                "%" + id + "%"));
    }

    @Test
    void whoeverLeavesAfterCheckingInCountsAsAbsent() throws Exception {
        UUID id = confirmed(slotIn(SOON));
        assertEquals(409, post("/" + id + "/left", receptionist, null).status());
        post("/" + id + "/check-in", receptionist, null);

        assertEquals("NO_SHOW", post("/" + id + "/left", receptionist, null).text("status"));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM outbox_events "
                + "WHERE payload->>'type' = 'AppointmentNoShow' AND event_key = ?", Integer.class, id.toString()));
    }

    @Test
    void closesTheConsultationNobodyFinished() throws Exception {
        UUID id = confirmed(slotIn(SOON));
        jdbc.update("UPDATE appointments SET status = 'IN_CONSULTATION', start_at = now() - interval '2 days', "
                + "end_at = now() - interval '2 days' + interval '30 minutes' WHERE id = ?", id);

        noShows.closeMissed();

        assertEquals("COMPLETED", statusOf(id));
    }

    @Test
    void onlyAnAdministratorChangesTheRules() throws Exception {
        assertEquals(403, get("/settings", receptionist).status());
        assertEquals(3, get("/settings", administrator).body().path("holdMinutes").asInt());

        Map<String, Integer> rules = Map.of("holdMinutes", 5, "minimumNoticeMinutes", 60, "bookingHorizonDays", 30,
                "changeDeadlineHours", 12, "maximumReschedules", 1, "checkInOpensMinutes", 20,
                "checkInClosesMinutes", 10);
        Answer changed = send(HttpMethod.PUT, "/settings", administrator, rules);
        assertEquals(200, changed.status());
        assertEquals(5, changed.body().path("holdMinutes").asInt());
        assertEquals(400, send(HttpMethod.PUT, "/settings", administrator, Map.of("holdMinutes", 0)).status());
        assertEquals(403, send(HttpMethod.PUT, "/settings", receptionist, rules).status());
    }

    @Test
    void showsTheDayBoardAndTheWaitingQueue() throws Exception {
        Instant start = slotIn(SOON);
        UUID id = confirmed(start);
        String board = "{ dayBoard(date: \"" + clinicDate(start) + "\") { id patientName specialistName status } }";
        JsonNode entry = graphql(receptionist, board).path("data").path("dayBoard").get(0);
        assertEquals(id.toString(), entry.path("id").asText());
        assertEquals("Ana Perez", entry.path("patientName").asText());

        String queue = "{ waitingQueue(date: \"" + clinicDate(start) + "\") { id } }";
        assertEquals(0, graphql(receptionist, queue).path("data").path("waitingQueue").size());
        post("/" + id + "/check-in", receptionist, null);
        assertEquals(1, graphql(ophthalmologist, queue).path("data").path("waitingQueue").size());

        String otherDoctor = TestJwtKeys.token("OPHTHALMOLOGIST");
        PLATFORM.ownProfile(otherDoctor, UUID.randomUUID());
        assertEquals(0, graphql(otherDoctor, board).path("data").path("dayBoard").size());

        assertTrue(graphql(receptionist, "{ dayBoard(date: \"today\") { id } }").has("errors"));
        assertTrue(graphql(patient, board).has("errors"));
    }

    @Test
    void opensTheLiveStreamsByRole() throws Exception {
        assertEquals(200, mockMvc.perform(request(HttpMethod.GET, API + "/stream", receptionist))
                .andReturn().getResponse().getStatus());
        assertEquals(200, mockMvc.perform(request(HttpMethod.GET, API + "/availability/stream", patient))
                .andReturn().getResponse().getStatus());
        assertEquals(403, get("/stream", patient).status());
        assertEquals(403, get("/availability/stream", ophthalmologist).status());
    }

    private JsonNode graphql(String token, String query) throws Exception {
        MvcResult started = mockMvc.perform(request(HttpMethod.POST, API + "/graphql", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("query", query))))
                .andReturn();
        MvcResult finished = started.getRequest().isAsyncStarted()
                ? mockMvc.perform(asyncDispatch(started)).andReturn()
                : started;
        return objectMapper.readTree(finished.getResponse().getContentAsString());
    }
}
