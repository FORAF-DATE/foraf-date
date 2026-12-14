package org.foraf.srvc.functional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.foraf.srvc.testsupport.MedpStub;
import org.foraf.srvc.testsupport.TestJwtKeys;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

class CompatibilityApiIntegrationTest extends AbstractApiIntegrationTest {

    private static String specialistsOf(String serviceId) {
        return "/api/v1/services/" + serviceId + "/specialists";
    }

    private static String servicesOf(UUID specialistId) {
        return "/api/v1/specialists/" + specialistId + "/services";
    }

    private static String serviceKey(String serviceId) {
        return "catalog:service:" + serviceId + ":specialists";
    }

    private static String specialistKey(UUID specialistId) {
        return "catalog:specialist:" + specialistId + ":services";
    }

    // --- access

    @Test
    void onlyAdministratorsOphthalmologistsAndPatientsMayReadCompatibility() throws Exception {
        String serviceId = createService(RETINA, null).get("id").asText();
        MedpStub.Specialist specialist = MEDP.register("Ana", true, RETINA);

        call(HttpMethod.GET, specialistsOf(serviceId), null, null).andExpect(status().isUnauthorized());
        call(HttpMethod.GET, servicesOf(specialist.id()), null, null).andExpect(status().isUnauthorized());
        for (String token : List.of(receptionistToken, internalToken, ophthalmologistToken)) {
            call(HttpMethod.GET, specialistsOf(serviceId), token, null).andExpect(status().isForbidden());
            call(HttpMethod.GET, servicesOf(specialist.id()), token, null).andExpect(status().isForbidden());
        }
        for (String token : List.of(adminToken, patientToken)) {
            call(HttpMethod.GET, specialistsOf(serviceId), token, null).andExpect(status().isOk());
            call(HttpMethod.GET, servicesOf(specialist.id()), token, null).andExpect(status().isOk());
        }
        for (String token : List.of(TestJwtKeys.expiredToken("ADMINISTRATOR"),
                TestJwtKeys.tokenSignedWithAnotherKey("PATIENT"))) {
            call(HttpMethod.GET, specialistsOf(serviceId), token, null).andExpect(status().isUnauthorized());
        }
    }

    // --- specialists of a service

    @Test
    void listsTheActiveSpecialistsOfThePrimaryAndCompatibleSpecialtiesSortedByName() throws Exception {
        String serviceId = createService(RETINA, Set.of(GLAUCOMA)).get("id").asText();
        MedpStub.Specialist zoe = MEDP.register("Zoe Retina and Glaucoma", true, RETINA, GLAUCOMA);
        MedpStub.Specialist ana = MEDP.register("ana Retina", true, RETINA);
        MedpStub.Specialist beto = MEDP.register("Beto Glaucoma", true, GLAUCOMA);
        MEDP.register("Carla Cornea", true, CORNEA);
        MEDP.register("Dario Inactive Retina", false, RETINA);

        JsonNode list = read(call(HttpMethod.GET, specialistsOf(serviceId), patientToken, null).andExpect(status().isOk()));

        assertEquals(List.of(ana.id().toString(), beto.id().toString(), zoe.id().toString()), ids(list));
        assertEquals("ana Retina", list.get(0).get("fullName").asText());
        assertEquals(List.of(RETINA.toString(), GLAUCOMA.toString()).stream().sorted().toList(),
                values(list.get(2).get("specialtyIds")));
    }

    @Test
    void aServiceWithoutMatchingSpecialistsYieldsAnEmptyList() throws Exception {
        String serviceId = createService(CORNEA, null).get("id").asText();
        MEDP.register("Ana", true, RETINA);

        assertEquals(0, read(call(HttpMethod.GET, specialistsOf(serviceId), adminToken, null)).size());
    }

    @Test
    void anUnknownServiceIsNotFoundAndAMalformedIdIsABadRequest() throws Exception {
        call(HttpMethod.GET, specialistsOf(UUID.randomUUID().toString()), adminToken, null).andExpect(status().isNotFound());
        call(HttpMethod.GET, specialistsOf("not-a-uuid"), adminToken, null).andExpect(status().isBadRequest());
        call(HttpMethod.GET, servicesOf(UUID.randomUUID()), adminToken, null).andExpect(status().isNotFound());
        assertTrue(MEDP.requests().stream().noneMatch(request -> request.path().contains("not-a-uuid")));
    }

    @Test
    void anInactiveServiceIsHiddenFromNonAdministratorsAndNeverCached() throws Exception {
        String serviceId = createService(RETINA, null).get("id").asText();
        MEDP.register("Ana", true, RETINA);
        setServiceActive(serviceId, false);

        call(HttpMethod.GET, specialistsOf(serviceId), patientToken, null).andExpect(status().isNotFound());
        assertEquals(1, read(call(HttpMethod.GET, specialistsOf(serviceId), adminToken, null)).size());
        assertFalse(hasKey(serviceKey(serviceId)));
    }

    // --- services of a specialist

    @Test
    void listsTheActiveServicesMatchingAnySpecialtyOfTheSpecialist() throws Exception {
        String retina = createService(RETINA, null).get("id").asText();
        String compatibleWithGlaucoma = createService(CORNEA, Set.of(GLAUCOMA)).get("id").asText();
        String cornea = createService(CORNEA, null).get("id").asText();
        String retired = createService(RETINA, null).get("id").asText();
        setServiceActive(retired, false);
        MedpStub.Specialist specialist = MEDP.register("Ana", true, RETINA, GLAUCOMA);

        List<String> ids = ids(read(call(HttpMethod.GET, servicesOf(specialist.id()), patientToken, null)
                .andExpect(status().isOk())));

        assertTrue(ids.contains(retina));
        assertTrue(ids.contains(compatibleWithGlaucoma));
        assertFalse(ids.contains(cornea));
        assertFalse(ids.contains(retired));
    }

    @Test
    void aSpecialistWhoSelectedServicesIsOnlyCompatibleWithThose() throws Exception {
        String selected = createService(RETINA, null).get("id").asText();
        String other = createService(RETINA, null).get("id").asText();
        MedpStub.Specialist specialist = MEDP.register("Elena", true, RETINA);
        MEDP.select(specialist, java.util.UUID.fromString(selected));

        String services = call(HttpMethod.GET, servicesOf(specialist.id()), adminToken, null)
                .andReturn().getResponse().getContentAsString();
        assertTrue(services.contains(selected));
        assertFalse(services.contains(other));
        String specialists = call(HttpMethod.GET, specialistsOf(other), adminToken, null)
                .andReturn().getResponse().getContentAsString();
        assertFalse(specialists.contains(specialist.id().toString()));
    }

    @Test
    void anInactiveSpecialistHasNoServicesAndIsNotCached() throws Exception {
        createService(RETINA, null);
        MedpStub.Specialist inactive = MEDP.register("Inactive", false, RETINA);

        assertEquals(0, read(call(HttpMethod.GET, servicesOf(inactive.id()), adminToken, null)).size());
        assertFalse(hasKey(specialistKey(inactive.id())));
    }

    // --- relay of the caller's identity

    @Test
    void theCallersTokenAndCorrelationIdAreRelayedToTheSpecialistDirectory() throws Exception {
        String serviceId = createService(RETINA, null).get("id").asText();
        MEDP.register("Ana", true, RETINA);

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(specialistsOf(serviceId))
                .header("Authorization", "Bearer " + patientToken).header("X-Correlation-Id", "ft-relay-1"))
                .andExpect(status().isOk());

        MedpStub.Request request = MEDP.requests().get(0);
        assertEquals("Bearer " + patientToken, request.authorization());
        assertEquals("ft-relay-1", request.correlationId());
        assertTrue(request.query().contains("specialtyId=" + RETINA));
        assertTrue(request.query().contains("status=ACTIVE"));
    }

    // --- cache-aside

    @Test
    void aMissPopulatesTheCacheWithATimeToLiveAndAHitSkipsTheDirectory() throws Exception {
        String serviceId = createService(RETINA, null).get("id").asText();
        MEDP.register("Ana", true, RETINA);

        JsonNode first = read(call(HttpMethod.GET, specialistsOf(serviceId), adminToken, null));
        int callsAfterMiss = MEDP.requests().size();
        Long ttl = redis.getExpire(serviceKey(serviceId));
        JsonNode second = read(call(HttpMethod.GET, specialistsOf(serviceId), patientToken, null));

        assertEquals(first, second);
        assertEquals(callsAfterMiss, MEDP.requests().size());
        assertTrue(ttl != null && ttl > 300 && ttl <= 600, "TTL was " + ttl);
    }

    @Test
    void theServicesOfASpecialistAreCachedToo() throws Exception {
        createService(RETINA, null);
        MedpStub.Specialist specialist = MEDP.register("Ana", true, RETINA);

        JsonNode first = read(call(HttpMethod.GET, servicesOf(specialist.id()), adminToken, null));
        int callsAfterMiss = MEDP.requests().size();
        JsonNode second = read(call(HttpMethod.GET, servicesOf(specialist.id()), patientToken, null));

        assertEquals(first, second);
        assertEquals(callsAfterMiss, MEDP.requests().size());
        Long ttl = redis.getExpire(specialistKey(specialist.id()));
        assertTrue(ttl != null && ttl > 300 && ttl <= 600, "TTL was " + ttl);
    }

    @Test
    void aCachedAnswerIsServedEvenWhenTheDirectoryIsDown() throws Exception {
        String serviceId = createService(RETINA, null).get("id").asText();
        MedpStub.Specialist specialist = MEDP.register("Ana", true, RETINA);
        call(HttpMethod.GET, specialistsOf(serviceId), adminToken, null);
        call(HttpMethod.GET, servicesOf(specialist.id()), adminToken, null);

        MEDP.failWith(500);

        assertEquals(1, read(call(HttpMethod.GET, specialistsOf(serviceId), patientToken, null)).size());
        assertTrue(read(call(HttpMethod.GET, servicesOf(specialist.id()), patientToken, null)).size() >= 1);
    }

    // --- directory failures

    @Test
    void anUnavailableDirectoryWithoutCacheIsServiceUnavailableAndNothingIsCached() throws Exception {
        String serviceId = createService(RETINA, null).get("id").asText();
        MedpStub.Specialist specialist = MEDP.register("Ana", true, RETINA);
        MEDP.failWith(500);

        call(HttpMethod.GET, specialistsOf(serviceId), adminToken, null).andExpect(status().isServiceUnavailable());
        call(HttpMethod.GET, servicesOf(specialist.id()), adminToken, null).andExpect(status().isServiceUnavailable());

        assertFalse(hasKey(serviceKey(serviceId)));
        assertFalse(hasKey(specialistKey(specialist.id())));
        assertTrue(MEDP.requests().size() > 2, "the failing calls are retried");
    }

    @Test
    void aSlowDirectoryIsCutOffByTheTimeLimit() throws Exception {
        String serviceId = createService(RETINA, null).get("id").asText();
        MEDP.register("Ana", true, RETINA);
        MEDP.answerAfter(4000);

        long started = System.currentTimeMillis();
        call(HttpMethod.GET, specialistsOf(serviceId), adminToken, null).andExpect(status().isServiceUnavailable());

        assertTrue(System.currentTimeMillis() - started < 12000, "bounded by the time limit and retries");
    }

    @Test
    void aTokenRejectedByTheDirectoryIsForbiddenAndNotRetried() throws Exception {
        String serviceId = createService(RETINA, null).get("id").asText();
        MEDP.failWith(403);

        call(HttpMethod.GET, specialistsOf(serviceId), adminToken, null).andExpect(status().isForbidden());

        assertEquals(1, MEDP.requests().size());
    }

    @Test
    void aSpecialistTheDirectoryDoesNotKnowIsNotFound() throws Exception {
        call(HttpMethod.GET, servicesOf(UUID.randomUUID()), patientToken, null).andExpect(status().isNotFound());
        assertFalse(redis.keys("catalog:specialist:*").iterator().hasNext());
    }

    // --- eviction

    @Test
    void aSpecialistStatusEventEvictsTheSpecialistAndEveryServiceList() throws Exception {
        String serviceId = createService(RETINA, null).get("id").asText();
        String other = createService(CORNEA, null).get("id").asText();
        MedpStub.Specialist specialist = MEDP.register("Ana", true, RETINA);
        MedpStub.Specialist unrelated = MEDP.register("Beto", true, CORNEA);
        call(HttpMethod.GET, specialistsOf(serviceId), adminToken, null);
        call(HttpMethod.GET, specialistsOf(other), adminToken, null);
        call(HttpMethod.GET, servicesOf(specialist.id()), adminToken, null);
        call(HttpMethod.GET, servicesOf(unrelated.id()), adminToken, null);
        assertTrue(hasKey(serviceKey(serviceId)) && hasKey(specialistKey(specialist.id())));

        publishMedpEvent(STATUS_CHANGED, specialist.id());

        assertTrue(eventually(() -> !hasKey(specialistKey(specialist.id())) && !hasKey(serviceKey(serviceId))
                && !hasKey(serviceKey(other))));
        assertTrue(hasKey(specialistKey(unrelated.id())), "other specialists' service lists are not affected");
    }

    @Test
    void aSpecialtiesEventEvictsTheCachesAndTheNextReadReflectsTheChange() throws Exception {
        String retinaService = createService(RETINA, null).get("id").asText();
        String corneaService = createService(CORNEA, null).get("id").asText();
        MedpStub.Specialist specialist = MEDP.register("Ana", true, RETINA);
        assertEquals(1, ids(read(call(HttpMethod.GET, specialistsOf(retinaService), adminToken, null))).size());
        assertEquals(0, ids(read(call(HttpMethod.GET, specialistsOf(corneaService), adminToken, null))).size());

        MEDP.reset();
        MedpStub.Specialist moved = MEDP.register("Ana", true, CORNEA);
        publishMedpEvent(SPECIALTIES_CHANGED, specialist.id());
        assertTrue(eventually(() -> !hasKey(serviceKey(retinaService)) && !hasKey(serviceKey(corneaService))));

        assertEquals(0, ids(read(call(HttpMethod.GET, specialistsOf(retinaService), adminToken, null))).size());
        assertEquals(List.of(moved.id().toString()),
                ids(read(call(HttpMethod.GET, specialistsOf(corneaService), adminToken, null))));
    }

    @Test
    void aMalformedEventIsDroppedAndTheConsumerKeepsWorking() throws Exception {
        String serviceId = createService(RETINA, null).get("id").asText();
        MedpStub.Specialist specialist = MEDP.register("Ana", true, RETINA);
        call(HttpMethod.GET, specialistsOf(serviceId), adminToken, null);

        publishRawMedpMessage(STATUS_CHANGED, "this is not json");
        publishRawMedpMessage(STATUS_CHANGED, "{\"unexpected\":true}");
        Thread.sleep(500);
        assertTrue(hasKey(serviceKey(serviceId)), "malformed events evict nothing");

        publishMedpEvent(STATUS_CHANGED, specialist.id());
        assertTrue(eventually(() -> !hasKey(serviceKey(serviceId))));
    }

    @Test
    void changingAServiceEvictsTheCompatibilityListsThatDependOnIt() throws Exception {
        JsonNode service = createService(RETINA, null);
        String serviceId = service.get("id").asText();
        MedpStub.Specialist specialist = MEDP.register("Ana", true, RETINA);
        call(HttpMethod.GET, specialistsOf(serviceId), adminToken, null);
        call(HttpMethod.GET, servicesOf(specialist.id()), adminToken, null);

        call(HttpMethod.PUT, SERVICES + "/" + serviceId, adminToken, serviceBody(RETINA, Set.of(GLAUCOMA),
                service.get("code").asText(), service.get("name").asText(), 30)).andExpect(status().isOk());

        assertFalse(hasKey(serviceKey(serviceId)));
        assertFalse(hasKey(specialistKey(specialist.id())));
        MedpStub.Specialist glaucoma = MEDP.register("Beto Glaucoma", true, GLAUCOMA);
        assertTrue(ids(read(call(HttpMethod.GET, specialistsOf(serviceId), adminToken, null)))
                .contains(glaucoma.id().toString()));
    }

    // --- helpers

    private static List<String> values(JsonNode array) {
        List<String> values = new ArrayList<>();
        array.forEach(node -> values.add(node.asText()));
        return values;
    }

    private static List<String> ids(JsonNode array) {
        List<String> ids = new ArrayList<>();
        array.forEach(node -> ids.add(node.get("id").asText()));
        return ids;
    }
}
