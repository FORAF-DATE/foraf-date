package org.foraf.medp.functional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.foraf.medp.testsupport.TestJwtKeys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;

class AvailableSlotsApiIntegrationTest extends AbstractApiIntegrationTest {

    /** 2035-01-01 is a Monday; the schedule below is 08:00-10:00 in Guayaquil (UTC-5), that is 13:00-15:00Z. */
    private static final String FROM = "2035-01-01";
    private static final String TO = "2035-01-07";
    private static final String MONDAY_WINDOW = """
            {"schedules":[{"dayOfWeek":1,"startTime":"08:00","endTime":"10:00"}]}
            """;

    @Autowired
    private CircuitBreakerRegistry breakers;

    private UUID retina;
    private UUID glaucoma;
    private UUID serviceId;

    @BeforeEach
    void registerService() {
        retina = createSpecialty();
        glaucoma = createSpecialty();
        serviceId = UUID.randomUUID();
        CATALOG.register(serviceId, 30, retina, List.of());
    }

    // --- helpers

    private JsonNode createSpecialistOf(UUID... specialties) throws Exception {
        return read(call(HttpMethod.POST, SPECIALISTS, adminToken,
                specialistBody(UUID.randomUUID(), uniqueLicense(), specialties)));
    }

    /** An active specialist of retina who works on Mondays from 08:00 to 10:00. */
    private String workingSpecialist() throws Exception {
        String id = createSpecialistOf(retina).get("id").asText();
        call(HttpMethod.PUT, SPECIALISTS + "/" + id + "/schedules", adminToken, MONDAY_WINDOW)
                .andExpect(status().isOk());
        return id;
    }

    private static String url(String specialistId, Object service, String from, String to) {
        return SPECIALISTS + "/" + specialistId + "/available-slots?serviceId=" + service + "&from=" + from + "&to="
                + to;
    }

    private JsonNode slots(String token, String specialistId, UUID service) throws Exception {
        return read(call(HttpMethod.GET, url(specialistId, service, FROM, TO), token, null)
                .andExpect(status().isOk())).get("slots");
    }

    private String key(String specialistId, UUID service) {
        return "medp:slots:" + specialistId + ":" + service + ":" + FROM + ":" + TO;
    }

    private String createBlock(String specialistId, String startAt, String endAt) throws Exception {
        return read(call(HttpMethod.POST, SPECIALISTS + "/" + specialistId + "/blocks", adminToken, """
                {"startAt":"%s","endAt":"%s","blockType":"OTHER","reason":"functional test"}
                """.formatted(startAt, endAt)).andExpect(status().isCreated())).get("id").asText();
    }

    // --- computing

    @Test
    void listsTheExactSlotsOfTheRequestedRangeInUtc() throws Exception {
        String specialistId = workingSpecialist();

        JsonNode body = read(call(HttpMethod.GET, url(specialistId, serviceId, FROM, TO), adminToken, null)
                .andExpect(status().isOk()));

        assertEquals(specialistId, body.get("specialistId").asText());
        assertEquals(serviceId.toString(), body.get("serviceId").asText());
        assertEquals(FROM, body.get("from").asText());
        assertEquals(TO, body.get("to").asText());
        JsonNode slots = body.get("slots");
        assertEquals(4, slots.size());
        assertEquals("2035-01-01T13:00:00Z", slots.get(0).get("startAt").asText());
        assertEquals("2035-01-01T13:30:00Z", slots.get(0).get("endAt").asText());
        assertEquals("2035-01-01T15:00:00Z", slots.get(3).get("endAt").asText());
    }

    @Test
    void repeatsTheWeeklyScheduleOnEveryMatchingDateOfTheRange() throws Exception {
        String specialistId = workingSpecialist();

        JsonNode slots = read(call(HttpMethod.GET, url(specialistId, serviceId, FROM, "2035-01-15"), adminToken,
                null).andExpect(status().isOk())).get("slots");

        assertEquals(12, slots.size());
        assertEquals("2035-01-08T13:00:00Z", slots.get(4).get("startAt").asText());
        assertEquals("2035-01-15T13:00:00Z", slots.get(8).get("startAt").asText());
    }

    @Test
    void aSpecialistWithEveryDayDeactivatedHasNoSlots() throws Exception {
        String specialistId = createSpecialistOf(retina).get("id").asText();
        call(HttpMethod.PUT, SPECIALISTS + "/" + specialistId + "/schedules", adminToken, "{\"schedules\":[]}")
                .andExpect(status().isOk());

        assertEquals(0, slots(adminToken, specialistId, serviceId).size());
    }

    @Test
    void activeBlocksAreSubtractedAndReleasedBlocksGiveTheTimeBack() throws Exception {
        String specialistId = workingSpecialist();
        String blockId = createBlock(specialistId, "2035-01-01T14:00:00Z", "2035-01-01T14:30:00Z");

        JsonNode blocked = slots(adminToken, specialistId, serviceId);
        assertEquals(3, blocked.size());
        assertEquals("2035-01-01T14:30:00Z", blocked.get(2).get("startAt").asText());

        call(HttpMethod.DELETE, SPECIALISTS + "/" + specialistId + "/blocks/" + blockId, adminToken, null)
                .andExpect(status().isOk());
        assertEquals(4, slots(adminToken, specialistId, serviceId).size());
    }

    @Test
    void theDurationOfTheServiceDecidesTheSlotLength() throws Exception {
        String specialistId = workingSpecialist();
        UUID longService = UUID.randomUUID();
        CATALOG.register(longService, 45, retina, List.of());

        JsonNode slots = slots(adminToken, specialistId, longService);

        assertEquals(2, slots.size());
        assertEquals("2035-01-01T13:45:00Z", slots.get(0).get("endAt").asText());
    }

    @Test
    void aSpecialistWithACompatibleSpecialtyGetsSlotsForTheService() throws Exception {
        String specialistId = createSpecialistOf(glaucoma).get("id").asText();
        call(HttpMethod.PUT, SPECIALISTS + "/" + specialistId + "/schedules", adminToken, MONDAY_WINDOW)
                .andExpect(status().isOk());
        CATALOG.register(serviceId, 30, retina, List.of(glaucoma));

        assertEquals(4, slots(adminToken, specialistId, serviceId).size());
    }

    // --- empty results

    @Test
    void anInactiveSpecialistHasNoSlotsForAnyRoleAndTheCatalogIsNotAsked() throws Exception {
        String specialistId = workingSpecialist();
        call(HttpMethod.PATCH, SPECIALISTS + "/" + specialistId + "/status", adminToken,
                "{\"status\":\"INACTIVE\"}").andExpect(status().isOk());
        CATALOG.reset();
        CATALOG.register(serviceId, 30, retina, List.of());

        assertEquals(0, slots(adminToken, specialistId, serviceId).size());
        assertEquals(0, CATALOG.requestCount());
    }

    @Test
    void aServiceThatIsUnknownOrDeactivatedHasNoSlots() throws Exception {
        String specialistId = workingSpecialist();

        assertEquals(0, slots(adminToken, specialistId, UUID.randomUUID()).size());

        CATALOG.remove(serviceId);
        assertEquals(0, slots(adminToken, specialistId, serviceId).size());
    }

    @Test
    void aServiceOfAnotherSpecialtyHasNoSlots() throws Exception {
        String specialistId = workingSpecialist();
        UUID otherService = UUID.randomUUID();
        CATALOG.register(otherService, 30, glaucoma, List.of());

        assertEquals(0, slots(adminToken, specialistId, otherService).size());
    }

    @Test
    void aRangeInThePastHasNoSlots() throws Exception {
        String specialistId = workingSpecialist();

        JsonNode body = read(call(HttpMethod.GET, url(specialistId, serviceId, "2020-01-06", "2020-01-12"),
                adminToken, null).andExpect(status().isOk()));

        assertEquals(0, body.get("slots").size());
    }

    // --- cache

    @Test
    void aMissIsCachedForTenMinutesAndAHitSkipsTheCatalog() throws Exception {
        String specialistId = workingSpecialist();

        JsonNode first = slots(adminToken, specialistId, serviceId);
        int catalogCalls = CATALOG.requestCount();
        Long ttl = redis.getExpire(key(specialistId, serviceId));
        JsonNode second = slots(adminToken, specialistId, serviceId);

        assertEquals(first, second);
        assertEquals(catalogCalls, CATALOG.requestCount());
        assertTrue(ttl != null && ttl > 500 && ttl <= 600, "TTL was " + ttl);
        assertTrue(slotsCacheKeyExists(specialistId, serviceId + ":" + FROM + ":" + TO));
    }

    @Test
    void emptyResultsAreCachedToo() throws Exception {
        String specialistId = workingSpecialist();
        UUID unknown = UUID.randomUUID();

        assertEquals(0, slots(adminToken, specialistId, unknown).size());

        assertTrue(hasKey(key(specialistId, unknown)));
    }

    @Test
    void aServiceChangeIsSeenOnceTheCachedEntryExpiresOrIsEvicted() throws Exception {
        String specialistId = workingSpecialist();
        assertEquals(4, slots(adminToken, specialistId, serviceId).size());

        CATALOG.register(serviceId, 60, retina, List.of());
        assertEquals(4, slots(adminToken, specialistId, serviceId).size(), "served from the cache");

        redis.delete(key(specialistId, serviceId));
        assertEquals(2, slots(adminToken, specialistId, serviceId).size());
    }

    @Test
    void aCatalogServiceEventEvictsTheSlotsOfThatServiceOnly() throws Exception {
        String specialistId = workingSpecialist();
        String otherService = UUID.randomUUID().toString();
        putSlotsCacheKey(specialistId, otherService + ":" + FROM + ":" + TO);

        for (String routingKey : List.of("catalog.service.status-changed")) {
            CATALOG.register(serviceId, 30, retina, List.of());
            redis.delete(key(specialistId, serviceId));
            assertEquals(4, slots(adminToken, specialistId, serviceId).size());
            CATALOG.register(serviceId, 60, retina, List.of());

            publishCatalogEvent(routingKey, serviceId);

            awaitEviction(specialistId, serviceId);
            assertEquals(2, slots(adminToken, specialistId, serviceId).size(), routingKey);
        }
        assertTrue(slotsCacheKeyExists(specialistId, otherService + ":" + FROM + ":" + TO));
    }

    private void awaitEviction(String specialistId, UUID service) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 10_000;
        while (hasKey(key(specialistId, service))) {
            assertTrue(System.currentTimeMillis() < deadline, "the cached slots were not evicted");
            Thread.sleep(50);
        }
    }

    @Test
    void replacingTheWeeklyScheduleEvictsTheCachedSlots() throws Exception {
        String specialistId = workingSpecialist();
        assertEquals(4, slots(adminToken, specialistId, serviceId).size());

        call(HttpMethod.PUT, SPECIALISTS + "/" + specialistId + "/schedules", adminToken, """
                {"schedules":[{"dayOfWeek":1,"startTime":"08:00","endTime":"09:00"}]}
                """).andExpect(status().isOk());

        assertFalse(hasKey(key(specialistId, serviceId)));
        assertEquals(2, slots(adminToken, specialistId, serviceId).size());
    }

    @Test
    void creatingAndReleasingABlockEvictTheCachedSlots() throws Exception {
        String specialistId = workingSpecialist();
        slots(adminToken, specialistId, serviceId);

        String blockId = createBlock(specialistId, "2035-01-01T14:00:00Z", "2035-01-01T14:30:00Z");
        assertFalse(hasKey(key(specialistId, serviceId)));

        slots(adminToken, specialistId, serviceId);
        call(HttpMethod.DELETE, SPECIALISTS + "/" + specialistId + "/blocks/" + blockId, adminToken, null)
                .andExpect(status().isOk());
        assertFalse(hasKey(key(specialistId, serviceId)));
    }

    @Test
    void changingTheStatusEvictsTheCachedSlots() throws Exception {
        String specialistId = workingSpecialist();
        slots(adminToken, specialistId, serviceId);

        call(HttpMethod.PATCH, SPECIALISTS + "/" + specialistId + "/status", adminToken,
                "{\"status\":\"INACTIVE\"}").andExpect(status().isOk());

        assertFalse(hasKey(key(specialistId, serviceId)));
        assertEquals(0, slots(adminToken, specialistId, serviceId).size());
    }

    @Test
    void changingTheSpecialtiesEvictsTheCachedSlots() throws Exception {
        JsonNode created = createSpecialistOf(retina);
        String specialistId = created.get("id").asText();
        call(HttpMethod.PUT, SPECIALISTS + "/" + specialistId + "/schedules", adminToken, MONDAY_WINDOW)
                .andExpect(status().isOk());
        assertEquals(4, slots(adminToken, specialistId, serviceId).size());

        call(HttpMethod.PUT, SPECIALISTS + "/" + specialistId, adminToken, """
                {"fullName":"Valeria Mendoza","professionalLicenseNumber":"%s","contactEmail":"vmendoza@foraf.org",
                 "specialtyIds":["%s"]}
                """.formatted(created.get("professionalLicenseNumber").asText(), glaucoma))
                .andExpect(status().isOk());

        assertFalse(hasKey(key(specialistId, serviceId)));
        assertEquals(0, slots(adminToken, specialistId, serviceId).size());
    }

    @Test
    void evictionOnlyTouchesTheEntriesOfTheSpecialistWhoseAgendaChanged() throws Exception {
        String changed = workingSpecialist();
        String other = workingSpecialist();
        slots(adminToken, changed, serviceId);
        slots(adminToken, other, serviceId);

        createBlock(changed, "2035-01-01T14:00:00Z", "2035-01-01T14:30:00Z");

        assertFalse(hasKey(key(changed, serviceId)));
        assertTrue(hasKey(key(other, serviceId)));
    }

    // --- access and validation

    @Test
    void onlyAdministratorsAndTheOwnerMayQuery() throws Exception {
        String specialistId = workingSpecialist();
        String url = url(specialistId, serviceId, FROM, TO);

        call(HttpMethod.GET, url, null, null).andExpect(status().isUnauthorized());
        call(HttpMethod.GET, url, TestJwtKeys.expiredToken(UUID.randomUUID(), "ADMIN"), null)
                .andExpect(status().isUnauthorized());
        call(HttpMethod.GET, url, TestJwtKeys.tokenSignedWithAnotherKey(UUID.randomUUID(), "ADMIN"), null)
                .andExpect(status().isUnauthorized());
        call(HttpMethod.GET, url, TestJwtKeys.token(UUID.randomUUID(), "RECEPTIONIST"), null)
                .andExpect(status().isForbidden());
        call(HttpMethod.GET, url, patientToken, null).andExpect(status().isForbidden());
        call(HttpMethod.GET, url, adminToken, null).andExpect(status().isOk());
    }

    @Test
    void anOphthalmologistOnlyQueriesTheirOwnSlots() throws Exception {
        JsonNode own = createSpecialistOf(retina);
        String ownId = own.get("id").asText();
        String owner = ownerToken(UUID.fromString(own.get("authUserId").asText()));
        String otherId = workingSpecialist();

        call(HttpMethod.GET, url(ownId, serviceId, FROM, TO), owner, null).andExpect(status().isOk());
        call(HttpMethod.GET, url(otherId, serviceId, FROM, TO), owner, null).andExpect(status().isForbidden());
        call(HttpMethod.GET, url(otherId, serviceId, FROM, TO), adminToken, null).andExpect(status().isOk());
    }

    @Test
    void invalidParametersAreABadRequestAndNothingIsCached() throws Exception {
        String specialistId = workingSpecialist();
        List<String> invalid = new ArrayList<>(List.of(
                url(specialistId, serviceId, TO, FROM),
                url(specialistId, serviceId, "2035-01-01", "2035-02-01"),
                url(specialistId, serviceId, "01/01/2035", TO),
                url(specialistId, serviceId, FROM, "not-a-date"),
                url(specialistId, "not-a-uuid", FROM, TO),
                SPECIALISTS + "/" + specialistId + "/available-slots?from=" + FROM + "&to=" + TO,
                SPECIALISTS + "/" + specialistId + "/available-slots?serviceId=" + serviceId + "&to=" + TO,
                SPECIALISTS + "/" + specialistId + "/available-slots?serviceId=" + serviceId + "&from=" + FROM,
                SPECIALISTS + "/not-a-uuid/available-slots?serviceId=" + serviceId + "&from=" + FROM + "&to=" + TO));
        for (String url : invalid) {
            call(HttpMethod.GET, url, adminToken, null).andExpect(status().isBadRequest());
        }

        assertTrue(redis.keys("medp:slots:" + specialistId + ":*").isEmpty());
        assertEquals(0, CATALOG.requestCount());
    }

    @Test
    void aRangeOfExactly31DaysIsAccepted() throws Exception {
        String specialistId = workingSpecialist();

        call(HttpMethod.GET, url(specialistId, serviceId, "2035-01-01", "2035-01-31"), adminToken, null)
                .andExpect(status().isOk());
    }

    @Test
    void anUnknownSpecialistIsNotFoundAndNothingIsCached() throws Exception {
        UUID unknown = UUID.randomUUID();

        call(HttpMethod.GET, url(unknown.toString(), serviceId, FROM, TO), adminToken, null)
                .andExpect(status().isNotFound());

        assertTrue(redis.keys("medp:slots:" + unknown + ":*").isEmpty());
    }

    // --- catalog failures

    @Test
    void aCatalogOutageWithoutKnownDataIsServiceUnavailableRetriedAndNotCached() throws Exception {
        String specialistId = workingSpecialist();
        CATALOG.failWith(500);

        call(HttpMethod.GET, url(specialistId, serviceId, FROM, TO), adminToken, null)
                .andExpect(status().isServiceUnavailable());

        assertEquals(3, CATALOG.requestCount(), "the failing call is attempted three times");
        assertFalse(hasKey(key(specialistId, serviceId)));
    }

    @Test
    void theLastKnownServiceIsUsedWhileTheCatalogIsDown() throws Exception {
        String specialistId = workingSpecialist();
        assertEquals(4, slots(adminToken, specialistId, serviceId).size());
        createBlock(specialistId, "2035-01-01T14:00:00Z", "2035-01-01T14:30:00Z");
        CATALOG.failWith(500);

        assertEquals(3, slots(adminToken, specialistId, serviceId).size());
    }

    @Test
    void aServiceThatTheCatalogNoLongerShowsIsForgottenAndNotReusedDuringAnOutage() throws Exception {
        String specialistId = workingSpecialist();
        slots(adminToken, specialistId, serviceId);
        CATALOG.remove(serviceId);
        redis.delete(key(specialistId, serviceId));
        assertEquals(0, slots(adminToken, specialistId, serviceId).size());
        redis.delete(key(specialistId, serviceId));
        CATALOG.failWith(500);

        call(HttpMethod.GET, url(specialistId, serviceId, FROM, TO), adminToken, null)
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void aChangedServiceIsNotAnsweredWithItsOldDataDuringAnOutage() throws Exception {
        String specialistId = workingSpecialist();
        slots(adminToken, specialistId, serviceId);
        CATALOG.failWith(500);

        publishCatalogEvent("catalog.service.status-changed", serviceId);
        awaitEviction(specialistId, serviceId);

        call(HttpMethod.GET, url(specialistId, serviceId, FROM, TO), adminToken, null)
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void aSlowCatalogIsCutOffByTheTimeLimit() throws Exception {
        String specialistId = workingSpecialist();
        CATALOG.answerAfter(4000);

        long started = System.currentTimeMillis();
        call(HttpMethod.GET, url(specialistId, serviceId, FROM, TO), adminToken, null)
                .andExpect(status().isServiceUnavailable());

        assertTrue(System.currentTimeMillis() - started < 15000, "bounded by the time limit and the retries");
    }

    @Test
    void repeatedCatalogFailuresOpenTheCircuitSoLaterQueriesFailFast() throws Exception {
        String specialistId = workingSpecialist();
        CATALOG.failWith(500);
        CircuitBreaker breaker = breakers.circuitBreaker("serviceCatalog");

        for (int i = 0; i < 6 && breaker.getState() != CircuitBreaker.State.OPEN; i++) {
            call(HttpMethod.GET, url(specialistId, serviceId, FROM, TO), adminToken, null)
                    .andExpect(status().isServiceUnavailable());
        }
        assertEquals(CircuitBreaker.State.OPEN, breaker.getState());
        int callsWhenOpen = CATALOG.requestCount();

        call(HttpMethod.GET, url(specialistId, serviceId, FROM, TO), adminToken, null)
                .andExpect(status().isServiceUnavailable());

        assertEquals(callsWhenOpen, CATALOG.requestCount());
    }

    // --- helpers

    private boolean hasKey(String key) {
        return Boolean.TRUE.equals(redis.hasKey(key));
    }
}
