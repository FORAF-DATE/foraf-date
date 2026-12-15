package org.foraf.medp.functional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.foraf.medp.testsupport.TestJwtKeys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

class ScheduleBlockApiIntegrationTest extends AbstractApiIntegrationTest {

    private static final String MONDAY_SCHEDULE = """
            {"schedules":[{"dayOfWeek":1,"startTime":"08:00","endTime":"13:00"},
                          {"dayOfWeek":1,"startTime":"14:00","endTime":"17:00"}]}
            """;

    private UUID ownerAuthUser;
    private String specialistId;
    private String ownerToken;
    private String schedulesPath;
    private String blocksPath;

    @BeforeEach
    void registerASpecialist() throws Exception {
        ownerAuthUser = UUID.randomUUID();
        specialistId = createSpecialist(ownerAuthUser).get("id").asText();
        ownerToken = ownerToken(ownerAuthUser);
        schedulesPath = SPECIALISTS + "/" + specialistId + "/schedules";
        blocksPath = SPECIALISTS + "/" + specialistId + "/blocks";
    }

    private static String block(String startAt, String endAt, String blockType) {
        return """
                {"startAt":"%s","endAt":"%s","blockType":"%s","reason":"Cataract surgery"}
                """.formatted(startAt, endAt, blockType);
    }

    private JsonNode createBlock(String token, String startAt, String endAt) throws Exception {
        return read(call(HttpMethod.POST, blocksPath, token, block(startAt, endAt, "SURGERY"))
                .andExpect(status().isCreated()));
    }

    private int storedSlots() {
        return jdbc.queryForObject("SELECT count(*) FROM weekly_schedules WHERE specialist_id = ?::uuid",
                Integer.class, specialistId);
    }

    // --- authentication and authorization

    @Test
    void requiresAuthenticationOnEveryAgendaEndpoint() throws Exception {
        call(HttpMethod.PUT, schedulesPath, null, MONDAY_SCHEDULE).andExpect(status().isUnauthorized());
        call(HttpMethod.POST, blocksPath, null, block("2026-12-15T09:00:00Z", "2026-12-15T10:00:00Z", "OTHER"))
                .andExpect(status().isUnauthorized());
        call(HttpMethod.DELETE, blocksPath + "/" + UUID.randomUUID(), null, null)
                .andExpect(status().isUnauthorized());
    }

    @Test
    void patientsAreForbiddenEvenWithAnInvalidBody() throws Exception {
        call(HttpMethod.PUT, schedulesPath, patientToken, MONDAY_SCHEDULE).andExpect(status().isForbidden());
        call(HttpMethod.PUT, schedulesPath, patientToken, "{}").andExpect(status().isForbidden());
        call(HttpMethod.POST, blocksPath, patientToken, "{}").andExpect(status().isForbidden());
        call(HttpMethod.DELETE, blocksPath + "/" + UUID.randomUUID(), patientToken, null)
                .andExpect(status().isForbidden());
    }

    @Test
    void anotherOphthalmologistCannotManageTheAgendaAndNothingChanges() throws Exception {
        String stranger = TestJwtKeys.token(UUID.randomUUID(), "OPHTHALMOLOGIST");
        JsonNode block = createBlock(ownerToken, "2026-12-15T09:00:00Z", "2026-12-15T10:00:00Z");

        call(HttpMethod.PUT, schedulesPath, stranger, MONDAY_SCHEDULE).andExpect(status().isForbidden());
        call(HttpMethod.POST, blocksPath, stranger,
                block("2026-12-16T09:00:00Z", "2026-12-16T10:00:00Z", "OTHER")).andExpect(status().isForbidden());
        call(HttpMethod.DELETE, blocksPath + "/" + block.get("id").asText(), stranger, null)
                .andExpect(status().isForbidden());

        assertEquals(0, storedSlots());
        assertEquals("ACTIVE", jdbc.queryForObject("SELECT status FROM schedule_blocks WHERE id = ?::uuid",
                String.class, block.get("id").asText()));
    }

    @Test
    void anUnknownSpecialistIsNotFound() throws Exception {
        String missing = SPECIALISTS + "/" + UUID.randomUUID();

        call(HttpMethod.PUT, missing + "/schedules", adminToken, MONDAY_SCHEDULE).andExpect(status().isNotFound());
        call(HttpMethod.POST, missing + "/blocks", adminToken,
                block("2026-12-15T09:00:00Z", "2026-12-15T10:00:00Z", "OTHER")).andExpect(status().isNotFound());
    }

    // --- weekly schedule

    @Test
    void theOwnerAndAnAdminReplaceTheWeeklySchedule() throws Exception {
        String queue = listenToEvents();

        call(HttpMethod.PUT, schedulesPath, ownerToken, MONDAY_SCHEDULE)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.specialistId").value(specialistId))
                .andExpect(jsonPath("$.schedules.length()").value(2))
                .andExpect(jsonPath("$.schedules[0].startTime").value("08:00:00"));
        assertEquals(2, storedSlots());

        call(HttpMethod.PUT, schedulesPath, adminToken, """
                {"schedules":[{"dayOfWeek":3,"startTime":"09:00","endTime":"12:00"}]}
                """).andExpect(status().isOk());
        assertEquals(1, storedSlots());

        Event first = nextEvent(queue);
        Event second = nextEvent(queue);
        assertNotNull(first);
        assertNotNull(second);
        assertEquals("medp.availability.updated", first.routingKey());
        assertEquals(specialistId, first.body().get("specialistId").asText());
        assertTrue(first.body().get("affectedDateRange").isNull());
    }

    @Test
    void anEmptyScheduleClearsTheAgenda() throws Exception {
        call(HttpMethod.PUT, schedulesPath, adminToken, MONDAY_SCHEDULE).andExpect(status().isOk());

        call(HttpMethod.PUT, schedulesPath, adminToken, "{\"schedules\":[]}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.schedules.length()").value(0));
        assertEquals(0, storedSlots());
    }

    @Test
    void aDeactivatedSpecialistCanReadButNotChangeTheirAgendaUntilReactivated() throws Exception {
        call(HttpMethod.PUT, schedulesPath, adminToken, MONDAY_SCHEDULE).andExpect(status().isOk());
        JsonNode created = read(call(HttpMethod.POST, blocksPath, ownerToken,
                block("2026-12-15T09:00:00Z", "2026-12-15T10:00:00Z", "SURGERY")).andExpect(status().isCreated()));
        call(HttpMethod.PATCH, SPECIALISTS + "/" + specialistId + "/status", adminToken,
                "{\"status\":\"INACTIVE\"}").andExpect(status().isOk());

        call(HttpMethod.PUT, schedulesPath, ownerToken, "{\"schedules\":[]}").andExpect(status().isForbidden());
        call(HttpMethod.POST, blocksPath, ownerToken,
                block("2026-12-16T09:00:00Z", "2026-12-16T10:00:00Z", "SURGERY")).andExpect(status().isForbidden());
        call(HttpMethod.DELETE, blocksPath + "/" + created.get("id").asText(), ownerToken, null)
                .andExpect(status().isForbidden());
        call(HttpMethod.GET, schedulesPath, ownerToken, null).andExpect(status().isOk());
        call(HttpMethod.GET, blocksPath, ownerToken, null).andExpect(status().isOk());
        assertEquals(2, storedSlots());

        call(HttpMethod.PUT, schedulesPath, adminToken, MONDAY_SCHEDULE).andExpect(status().isOk());
        call(HttpMethod.PATCH, SPECIALISTS + "/" + specialistId + "/status", adminToken,
                "{\"status\":\"ACTIVE\"}").andExpect(status().isOk());
        call(HttpMethod.PUT, schedulesPath, ownerToken, MONDAY_SCHEDULE).andExpect(status().isOk());
    }

    @Test
    void invalidSchedulesAreRejectedAndKeepThePreviousOne() throws Exception {
        call(HttpMethod.PUT, schedulesPath, adminToken, MONDAY_SCHEDULE).andExpect(status().isOk());
        String queue = listenToEvents();

        call(HttpMethod.PUT, schedulesPath, adminToken, """
                {"schedules":[{"dayOfWeek":2,"startTime":"08:00","endTime":"12:00"},
                              {"dayOfWeek":2,"startTime":"11:00","endTime":"14:00"}]}
                """).andExpect(status().isConflict());
        call(HttpMethod.PUT, schedulesPath, adminToken, """
                {"schedules":[{"dayOfWeek":2,"startTime":"12:00","endTime":"12:00"}]}
                """).andExpect(status().isBadRequest());
        call(HttpMethod.PUT, schedulesPath, adminToken, """
                {"schedules":[{"dayOfWeek":2,"startTime":"13:00","endTime":"12:00"}]}
                """).andExpect(status().isBadRequest());
        call(HttpMethod.PUT, schedulesPath, adminToken, """
                {"schedules":[{"dayOfWeek":9,"startTime":"08:00","endTime":"09:00"}]}
                """).andExpect(status().isBadRequest());
        call(HttpMethod.PUT, schedulesPath, adminToken, "{}").andExpect(status().isBadRequest());

        assertEquals(2, storedSlots());
        assertTrue(noEventArrives(queue));
    }

    @Test
    void touchingSlotsOnTheSameDayAreAccepted() throws Exception {
        call(HttpMethod.PUT, schedulesPath, adminToken, """
                {"schedules":[{"dayOfWeek":4,"startTime":"08:00","endTime":"13:00"},
                              {"dayOfWeek":4,"startTime":"13:00","endTime":"17:00"}]}
                """).andExpect(status().isOk());
    }

    // --- blocks

    @Test
    void theOwnerCreatesABlockRecordedUnderTheirUserAndAnnouncedWithAnEvent() throws Exception {
        putSlotsCacheKey(specialistId, "service-1:2026-12-15:2026-12-16");
        String queue = listenToEvents();

        JsonNode created = read(call(HttpMethod.POST, blocksPath, ownerToken,
                block("2026-12-15T09:00:00-05:00", "2026-12-15T12:00:00-05:00", "SURGERY"))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.blockType").value("SURGERY"))
                .andExpect(jsonPath("$.startAt").value("2026-12-15T14:00:00Z"))
                .andExpect(jsonPath("$.reason").value("Cataract surgery"))
                .andExpect(jsonPath("$.createdBy").value(ownerAuthUser.toString())));

        Event event = nextEvent(queue);
        assertNotNull(event);
        assertEquals("medp.availability.blocked", event.routingKey());
        assertEquals(created.get("id").asText(), event.body().get("blockId").asText());
        assertEquals(specialistId, event.body().get("specialistId").asText());
        assertEquals("2026-12-15T14:00:00Z", event.body().get("startAt").asText());
        assertEquals("2026-12-15T17:00:00Z", event.body().get("endAt").asText());
        assertFalse(slotsCacheKeyExists(specialistId, "service-1:2026-12-15:2026-12-16"));
    }

    @Test
    void anAdminCreatesABlockOnBehalfOfASpecialist() throws Exception {
        call(HttpMethod.POST, blocksPath, adminToken, block("2026-12-16T09:00:00Z", "2026-12-16T10:00:00Z", "ABSENCE"))
                .andExpect(status().isCreated());
    }

    @Test
    void overlappingActiveBlocksAreRejectedWhileTouchingOnesAreAccepted() throws Exception {
        createBlock(ownerToken, "2026-12-15T09:00:00Z", "2026-12-15T12:00:00Z");
        String queue = listenToEvents();

        call(HttpMethod.POST, blocksPath, adminToken, block("2026-12-15T11:00:00Z", "2026-12-15T13:00:00Z", "OTHER"))
                .andExpect(status().isConflict());
        call(HttpMethod.POST, blocksPath, adminToken, block("2026-12-15T09:00:00Z", "2026-12-15T12:00:00Z", "OTHER"))
                .andExpect(status().isConflict());
        assertTrue(noEventArrives(queue));

        call(HttpMethod.POST, blocksPath, adminToken, block("2026-12-15T12:00:00Z", "2026-12-15T13:00:00Z", "TRAINING"))
                .andExpect(status().isCreated());
        assertEquals(2, jdbc.queryForObject("SELECT count(*) FROM schedule_blocks WHERE specialist_id = ?::uuid",
                Integer.class, specialistId));
    }

    @Test
    void blocksOfDifferentSpecialistsDoNotConflict() throws Exception {
        createBlock(ownerToken, "2026-12-15T09:00:00Z", "2026-12-15T12:00:00Z");
        String other = createSpecialist(UUID.randomUUID()).get("id").asText();

        call(HttpMethod.POST, SPECIALISTS + "/" + other + "/blocks", adminToken,
                block("2026-12-15T09:00:00Z", "2026-12-15T12:00:00Z", "OTHER")).andExpect(status().isCreated());
    }

    @Test
    void invalidBlocksAreRejected() throws Exception {
        call(HttpMethod.POST, blocksPath, adminToken, block("2026-12-15T12:00:00Z", "2026-12-15T12:00:00Z", "OTHER"))
                .andExpect(status().isBadRequest());
        call(HttpMethod.POST, blocksPath, adminToken, block("2026-12-15T13:00:00Z", "2026-12-15T12:00:00Z", "OTHER"))
                .andExpect(status().isBadRequest());
        call(HttpMethod.POST, blocksPath, adminToken, block("2026-12-15T09:00:00Z", "2026-12-15T10:00:00Z", "FOO"))
                .andExpect(status().isBadRequest());
        call(HttpMethod.POST, blocksPath, adminToken,
                "{\"startAt\":\"2026-12-15T09:00:00Z\",\"endAt\":\"2026-12-15T10:00:00Z\"}")
                .andExpect(status().isBadRequest());
        call(HttpMethod.POST, blocksPath, adminToken, "{}").andExpect(status().isBadRequest());
        call(HttpMethod.POST, blocksPath, adminToken, "not json").andExpect(status().isBadRequest());
    }

    @Test
    void concurrentOverlappingBlockRequestsCreateExactlyOneBlock() throws Exception {
        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CyclicBarrier barrier = new CyclicBarrier(threads);
        List<Future<Integer>> results = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            int shift = i;
            Callable<Integer> task = () -> {
                barrier.await();
                return call(HttpMethod.POST, blocksPath, adminToken, block(
                        "2026-12-20T0" + (shift % 4) + ":00:00Z", "2026-12-20T09:00:00Z", "SURGERY"))
                        .andReturn().getResponse().getStatus();
            };
            results.add(pool.submit(task));
        }
        int created = 0;
        int conflicts = 0;
        for (Future<Integer> result : results) {
            int code = result.get();
            if (code == 201) {
                created++;
            } else if (code == 409) {
                conflicts++;
            }
        }
        pool.shutdown();

        assertEquals(1, created);
        assertEquals(threads - 1, conflicts);
        assertEquals(1, jdbc.queryForObject(
                "SELECT count(*) FROM schedule_blocks WHERE specialist_id = ?::uuid AND status = 'ACTIVE'",
                Integer.class, specialistId));
    }

    // --- release

    @Test
    void releasingABlockRecordsTheReleaseEvictsTheCacheAndPublishesTheAffectedRange() throws Exception {
        JsonNode block = createBlock(ownerToken, "2026-12-15T09:00:00Z", "2026-12-15T12:00:00Z");
        putSlotsCacheKey(specialistId, "service-1:2026-12-15:2026-12-16");
        String queue = listenToEvents();

        call(HttpMethod.DELETE, blocksPath + "/" + block.get("id").asText(), ownerToken, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RELEASED"))
                .andExpect(jsonPath("$.releasedAt").isNotEmpty());

        Event event = nextEvent(queue);
        assertNotNull(event);
        assertEquals("medp.availability.updated", event.routingKey());
        assertEquals("2026-12-15T09:00:00Z", event.body().get("affectedDateRange").get("startAt").asText());
        assertEquals("2026-12-15T12:00:00Z", event.body().get("affectedDateRange").get("endAt").asText());
        assertFalse(slotsCacheKeyExists(specialistId, "service-1:2026-12-15:2026-12-16"));
        assertNotNull(jdbc.queryForObject("SELECT released_at FROM schedule_blocks WHERE id = ?::uuid",
                java.sql.Timestamp.class, block.get("id").asText()));
    }

    @Test
    void releasingTwiceIsANoOpWithoutNewEventsOrCacheEviction() throws Exception {
        JsonNode block = createBlock(ownerToken, "2026-12-15T09:00:00Z", "2026-12-15T12:00:00Z");
        String path = blocksPath + "/" + block.get("id").asText();
        call(HttpMethod.DELETE, path, ownerToken, null).andExpect(status().isOk());
        putSlotsCacheKey(specialistId, "service-1:kept");
        String queue = listenToEvents();

        call(HttpMethod.DELETE, path, adminToken, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RELEASED"));

        assertTrue(noEventArrives(queue));
        assertTrue(slotsCacheKeyExists(specialistId, "service-1:kept"));
    }

    @Test
    void aReleasedRangeCanBeBlockedAgain() throws Exception {
        JsonNode block = createBlock(ownerToken, "2026-12-15T09:00:00Z", "2026-12-15T12:00:00Z");
        call(HttpMethod.DELETE, blocksPath + "/" + block.get("id").asText(), ownerToken, null)
                .andExpect(status().isOk());

        createBlock(ownerToken, "2026-12-15T09:00:00Z", "2026-12-15T12:00:00Z");
    }

    @Test
    void anUnknownBlockOrOneOfAnotherSpecialistIsNotFound() throws Exception {
        JsonNode block = createBlock(ownerToken, "2026-12-15T09:00:00Z", "2026-12-15T12:00:00Z");
        String other = createSpecialist(UUID.randomUUID()).get("id").asText();

        call(HttpMethod.DELETE, blocksPath + "/" + UUID.randomUUID(), adminToken, null)
                .andExpect(status().isNotFound());
        call(HttpMethod.DELETE, SPECIALISTS + "/" + other + "/blocks/" + block.get("id").asText(), adminToken, null)
                .andExpect(status().isNotFound());
        call(HttpMethod.DELETE, blocksPath + "/not-a-uuid", adminToken, null).andExpect(status().isBadRequest());
    }

    // --- reading the agenda

    @Test
    void readingTheAgendaRequiresAuthenticationAndAnAllowedRole() throws Exception {
        String receptionist = TestJwtKeys.token(UUID.randomUUID(), "RECEPTIONIST");
        for (String path : new String[] {schedulesPath, blocksPath}) {
            call(HttpMethod.GET, path, null, null).andExpect(status().isUnauthorized());
            call(HttpMethod.GET, path, patientToken, null).andExpect(status().isForbidden());
            call(HttpMethod.GET, path, receptionist, null).andExpect(status().isForbidden());
        }
    }

    @Test
    void anotherOphthalmologistCannotReadTheAgenda() throws Exception {
        String stranger = TestJwtKeys.token(UUID.randomUUID(), "OPHTHALMOLOGIST");

        call(HttpMethod.GET, schedulesPath, stranger, null).andExpect(status().isForbidden());
        call(HttpMethod.GET, blocksPath, stranger, null).andExpect(status().isForbidden());
    }

    @Test
    void readingAnUnknownSpecialistIsNotFound() throws Exception {
        String missing = SPECIALISTS + "/" + UUID.randomUUID();

        call(HttpMethod.GET, missing + "/schedules", adminToken, null).andExpect(status().isNotFound());
        call(HttpMethod.GET, missing + "/blocks", adminToken, null).andExpect(status().isNotFound());
    }

    @Test
    void aSpecialistWithoutAgendaReturnsEmptyLists() throws Exception {
        call(HttpMethod.GET, schedulesPath, ownerToken, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.specialistId").value(specialistId))
                .andExpect(jsonPath("$.schedules.length()").value(0));
        call(HttpMethod.GET, blocksPath, adminToken, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void theOwnerAndAnAdminReadTheStoredWeeklySchedule() throws Exception {
        call(HttpMethod.PUT, schedulesPath, ownerToken, MONDAY_SCHEDULE).andExpect(status().isOk());

        for (String token : new String[] {ownerToken, adminToken}) {
            call(HttpMethod.GET, schedulesPath, token, null)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.specialistId").value(specialistId))
                    .andExpect(jsonPath("$.schedules.length()").value(2))
                    .andExpect(jsonPath("$.schedules[0].dayOfWeek").value(1))
                    .andExpect(jsonPath("$.schedules[0].startTime").value("08:00:00"))
                    .andExpect(jsonPath("$.schedules[1].startTime").value("14:00:00"));
        }
    }

    @Test
    void blocksAreListedByStartDateAndFilteredByStatus() throws Exception {
        JsonNode later = createBlock(ownerToken, "2026-12-17T09:00:00Z", "2026-12-17T10:00:00Z");
        JsonNode earlier = createBlock(ownerToken, "2026-12-15T09:00:00Z", "2026-12-15T10:00:00Z");
        call(HttpMethod.DELETE, blocksPath + "/" + later.get("id").asText(), ownerToken, null)
                .andExpect(status().isOk());

        call(HttpMethod.GET, blocksPath, ownerToken, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(earlier.get("id").asText()))
                .andExpect(jsonPath("$[0].status").value("ACTIVE"))
                .andExpect(jsonPath("$[1].id").value(later.get("id").asText()))
                .andExpect(jsonPath("$[1].status").value("RELEASED"))
                .andExpect(jsonPath("$[1].releasedAt").isNotEmpty());
        call(HttpMethod.GET, blocksPath + "?status=ACTIVE", adminToken, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(earlier.get("id").asText()));
        call(HttpMethod.GET, blocksPath + "?status=RELEASED", adminToken, null)
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(later.get("id").asText()));
        call(HttpMethod.GET, blocksPath + "?status=UNKNOWN", adminToken, null)
                .andExpect(status().isBadRequest());
    }
}
