package org.foraf.medp.functional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The live agenda stream: a change in an agenda reaches the clients that follow that specialist, through Redis. */
class AgendaStreamApiIntegrationTest extends AbstractApiIntegrationTest {

    private static final String STREAM = SPECIALISTS + "/availability-stream";

    @Test
    void pushesAgendaChangesOnlyToTheClientsThatFollowThatSpecialist() throws Exception {
        String changed = createSpecialist(UUID.randomUUID()).get("id").asText();
        String other = createSpecialist(UUID.randomUUID()).get("id").asText();
        call(HttpMethod.PUT, SPECIALISTS + "/" + changed + "/schedules", adminToken,
                "{\"schedules\":[{\"dayOfWeek\":1,\"startTime\":\"08:00\",\"endTime\":\"15:00\"}]}");
        MockHttpServletResponse all = open(STREAM);
        MockHttpServletResponse following = open(STREAM + "?specialistId=" + changed);
        MockHttpServletResponse unrelated = open(STREAM + "?specialistId=" + other);
        assertTrue(all.getContentAsString().contains(":connected"));

        // A Monday at 10:00 of the clinic, inside its working hours.
        Instant start = LocalDate.now().with(java.time.temporal.TemporalAdjusters.next(java.time.DayOfWeek.MONDAY))
                .atTime(15, 0).toInstant(ZoneOffset.UTC);
        call(HttpMethod.POST, SPECIALISTS + "/" + changed + "/blocks", adminToken,
                "{\"startAt\":\"%s\",\"endAt\":\"%s\",\"blockType\":\"ABSENCE\",\"reason\":\"Leave\"}"
                        .formatted(start, start.plus(Duration.ofHours(1))));

        awaitContent(all, changed);
        awaitContent(following, changed);
        assertTrue(all.getContentAsString().contains("event:agenda-update"));
        assertFalse(unrelated.getContentAsString().contains("event:agenda-update"));
    }

    @Test
    void anOphthalmologistOnlyFollowsTheirOwnAgenda() throws Exception {
        JsonNode own = createSpecialist(UUID.randomUUID());
        String ownId = own.get("id").asText();
        String owner = ownerToken(UUID.fromString(own.get("authUserId").asText()));
        String otherId = createSpecialist(UUID.randomUUID()).get("id").asText();

        open(STREAM + "?specialistId=" + ownId, owner);
        call(HttpMethod.GET, STREAM + "?specialistId=" + otherId, owner, null).andExpect(status().isForbidden());
        call(HttpMethod.GET, STREAM, owner, null).andExpect(status().isForbidden());
    }

    private MockHttpServletResponse open(String path) throws Exception {
        return open(path, adminToken);
    }

    private MockHttpServletResponse open(String path, String token) throws Exception {
        return mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(path)
                        .header("Authorization", "Bearer " + token))
                .andExpect(request().asyncStarted())
                .andReturn().getResponse();
    }

    /** The update travels through Redis, so it arrives a moment after the request that caused it. */
    private static void awaitContent(MockHttpServletResponse response, String expected) throws Exception {
        Instant deadline = Instant.now().plusSeconds(10);
        while (!response.getContentAsString().contains(expected)) {
            assertTrue(Instant.now().isBefore(deadline), "No agenda update arrived on the stream");
            Thread.sleep(50);
        }
    }
}
