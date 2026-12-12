package org.foraf.srvc.functional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.foraf.srvc.testsupport.TestJwtKeys;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

class ServiceApiIntegrationTest extends AbstractApiIntegrationTest {

    // --- creating

    @Test
    void anAdministratorCreatesAnActiveServiceAndGetsItBack() throws Exception {
        String code = uniqueCode().toLowerCase();
        String body = serviceBody(RETINA, Set.of(GLAUCOMA, RETINA), code, "  Retina OCT " + UUID.randomUUID(), 30);

        JsonNode created = read(call(HttpMethod.POST, SERVICES, adminToken, body).andExpect(status().isCreated())
                .andExpect(header().exists("Location")));

        assertEquals(code.toUpperCase(), created.get("code").asText());
        assertTrue(created.get("active").asBoolean());
        assertEquals(RETINA.toString(), created.get("specialtyId").asText());
        assertEquals(List.of(GLAUCOMA.toString()), values(created.get("compatibleSpecialtyIds")));
        assertEquals(standardPrice().doubleValue(), created.get("price").asDouble());
        call(HttpMethod.GET, SERVICES + "/" + created.get("id").asText(), null, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.name").value(created.get("name").asText()));
    }

    @Test
    void invalidDataIsRejectedWithBadRequest() throws Exception {
        String unique = "Invalid " + UUID.randomUUID();
        for (String body : List.of(
                serviceBody(RETINA, null, uniqueCode(), unique, 0),
                serviceBody(RETINA, null, uniqueCode(), unique, -5),
                serviceBody(RETINA, null, " ", unique, 30),
                serviceBody(RETINA, null, uniqueCode(), " ", 30),
                serviceBody(RETINA, null, "C".repeat(41), unique, 30),
                serviceBody(null, null, uniqueCode(), unique, 30),
                "{ not json")) {
            call(HttpMethod.POST, SERVICES, adminToken, body).andExpect(status().isBadRequest());
        }
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM ophthalmic_services WHERE name = ?", Integer.class, unique));
    }

    @Test
    void aPriceSentInTheBodyIsIgnoredBecauseEveryServiceShowsTheStandardPrice() throws Exception {
        ObjectNode body = (ObjectNode) objectMapper.readTree(
                serviceBody(RETINA, null, uniqueCode(), "Priced " + UUID.randomUUID(), 30));
        body.put("price", 999);

        call(HttpMethod.POST, SERVICES, adminToken, body.toString())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.price").value(standardPrice().doubleValue()));
    }

    @Test
    void anUnknownOrInactiveSpecialtyIsNotFound() throws Exception {
        call(HttpMethod.POST, SERVICES, adminToken, serviceBody(UUID.randomUUID(), null)).andExpect(status().isNotFound());
        call(HttpMethod.POST, SERVICES, adminToken, serviceBody(RETINA, Set.of(UUID.randomUUID())))
                .andExpect(status().isNotFound());
        UUID inactive = UUID.randomUUID();
        jdbc.update("INSERT INTO specialties (id, code, name, active) VALUES (?, ?, ?, false)", inactive,
                "OFF" + inactive.toString().substring(0, 8), "Inactive " + inactive);
        call(HttpMethod.POST, SERVICES, adminToken, serviceBody(inactive, null)).andExpect(status().isNotFound());
        call(HttpMethod.POST, SERVICES, adminToken, serviceBody(RETINA, Set.of(inactive))).andExpect(status().isNotFound());
    }

    @Test
    void aDuplicateCodeOrNameIsAConflict() throws Exception {
        JsonNode existing = createService(RETINA, null);

        call(HttpMethod.POST, SERVICES, adminToken, serviceBody(RETINA, null, existing.get("code").asText().toLowerCase(),
                "Other " + UUID.randomUUID(), 30)).andExpect(status().isConflict());
        call(HttpMethod.POST, SERVICES, adminToken, serviceBody(RETINA, null, uniqueCode(), existing.get("name").asText(),
                30)).andExpect(status().isConflict());
    }

    @Test
    void concurrentCreationsWithTheSameCodeYieldOneServiceAndConflicts() throws Exception {
        String code = uniqueCode();
        int requests = 10;
        ExecutorService pool = Executors.newFixedThreadPool(requests);
        try {
            List<Future<Integer>> results = new ArrayList<>();
            for (int i = 0; i < requests; i++) {
                String body = serviceBody(RETINA, null, code, "Racing " + UUID.randomUUID(), 30);
                results.add(pool.submit(() -> statusOf(call(HttpMethod.POST, SERVICES, adminToken, body))));
            }
            int created = 0;
            int conflicts = 0;
            for (Future<Integer> result : results) {
                int status = result.get();
                created += status == 201 ? 1 : 0;
                conflicts += status == 409 ? 1 : 0;
            }
            assertEquals(1, created);
            assertEquals(requests - 1, conflicts);
        } finally {
            pool.shutdownNow();
        }
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM ophthalmic_services WHERE code = ?", Integer.class, code));
    }

    // --- authentication and roles

    @Test
    void mutationsRequireAnAdministrator() throws Exception {
        JsonNode service = createService(RETINA, null);
        String id = service.get("id").asText();
        String update = serviceBody(RETINA, null, service.get("code").asText(), service.get("name").asText(), 30);

        call(HttpMethod.POST, SERVICES, null, serviceBody(RETINA, null)).andExpect(status().isUnauthorized());
        call(HttpMethod.PUT, SERVICES + "/" + id, null, update).andExpect(status().isUnauthorized());
        call(HttpMethod.PATCH, SERVICES + "/" + id + "/status", null, "{\"active\":false}").andExpect(status().isUnauthorized());
        for (String token : List.of(receptionistToken, patientToken, ophthalmologistToken, internalToken)) {
            call(HttpMethod.POST, SERVICES, token, serviceBody(RETINA, null)).andExpect(status().isForbidden());
            call(HttpMethod.PUT, SERVICES + "/" + id, token, update).andExpect(status().isForbidden());
            call(HttpMethod.PATCH, SERVICES + "/" + id + "/status", token, "{\"active\":false}")
                    .andExpect(status().isForbidden());
        }
        assertTrue(read(call(HttpMethod.GET, SERVICES + "/" + id, null, null)).get("active").asBoolean());
    }

    @Test
    void invalidTokensAreRejectedWithUnauthorized() throws Exception {
        for (String token : List.of(TestJwtKeys.expiredToken("ADMINISTRATOR"),
                TestJwtKeys.tokenSignedWithAnotherKey("ADMINISTRATOR"), TestJwtKeys.wrongAudienceToken("ADMINISTRATOR"),
                "not-a-jwt")) {
            call(HttpMethod.POST, SERVICES, token, serviceBody(RETINA, null)).andExpect(status().isUnauthorized());
        }
    }

    @Test
    void theSessionCookieIsAcceptedInPlaceOfTheAuthorizationHeader() throws Exception {
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(SERVICES)
                        .cookie(new jakarta.servlet.http.Cookie("foraf_session", adminToken))
                        .contentType("application/json").content(serviceBody(RETINA, null)))
                .andExpect(status().isCreated());
    }

    // --- reading

    @Test
    void catalogReadsArePublicAndHideInactiveServicesFromEveryoneButAdministrators() throws Exception {
        JsonNode active = createService(RETINA, null);
        JsonNode inactive = createService(RETINA, null);
        setServiceActive(inactive.get("id").asText(), false);

        for (String token : new String[] {null, patientToken, receptionistToken, ophthalmologistToken}) {
            assertTrue(ids(read(call(HttpMethod.GET, SERVICES, token, null))).contains(active.get("id").asText()));
            assertFalse(ids(read(call(HttpMethod.GET, SERVICES, token, null))).contains(inactive.get("id").asText()));
            call(HttpMethod.GET, SERVICES + "/" + active.get("id").asText(), token, null).andExpect(status().isOk());
            call(HttpMethod.GET, SERVICES + "/" + inactive.get("id").asText(), token, null).andExpect(status().isNotFound());
        }
        assertTrue(ids(read(call(HttpMethod.GET, SERVICES, adminToken, null))).contains(inactive.get("id").asText()));
        call(HttpMethod.GET, SERVICES + "/" + inactive.get("id").asText(), adminToken, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
    }

    @Test
    void anUnknownOrMalformedServiceIdIsRejected() throws Exception {
        call(HttpMethod.GET, SERVICES + "/" + UUID.randomUUID(), null, null).andExpect(status().isNotFound());
        call(HttpMethod.GET, SERVICES + "/not-a-uuid", null, null).andExpect(status().isBadRequest());
    }

    @Test
    void specialtiesArePublicAndHideInactiveOnesFromEveryoneButAdministrators() throws Exception {
        UUID inactive = UUID.randomUUID();
        jdbc.update("INSERT INTO specialties (id, code, name, active) VALUES (?, ?, ?, false)", inactive,
                "OLD" + inactive.toString().substring(0, 8), "Retired " + inactive);

        JsonNode publicList = read(call(HttpMethod.GET, "/api/v1/specialties", null, null).andExpect(status().isOk()));
        JsonNode adminList = read(call(HttpMethod.GET, "/api/v1/specialties", adminToken, null));

        assertTrue(ids(publicList).contains(RETINA.toString()));
        assertFalse(ids(publicList).contains(inactive.toString()));
        assertTrue(ids(adminList).contains(inactive.toString()));
    }

    // --- updating and changing status

    @Test
    void anUpdateReplacesTheDetailsAndKeepsTheCompatibleSetWhenItIsOmitted() throws Exception {
        JsonNode service = createService(RETINA, Set.of(GLAUCOMA));
        String id = service.get("id").asText();
        String renamed = "Renamed " + UUID.randomUUID();

        call(HttpMethod.PUT, SERVICES + "/" + id, adminToken,
                serviceBody(RETINA, null, service.get("code").asText(), renamed, 45))
                .andExpect(status().isOk()).andExpect(jsonPath("$.name").value(renamed))
                .andExpect(jsonPath("$.durationMinutes").value(45)).andExpect(jsonPath("$.price").value(standardPrice().doubleValue()))
                .andExpect(jsonPath("$.compatibleSpecialtyIds[0]").value(GLAUCOMA.toString()));
        call(HttpMethod.PUT, SERVICES + "/" + id, adminToken,
                serviceBody(RETINA, Set.of(CORNEA), service.get("code").asText(), renamed, 45))
                .andExpect(status().isOk()).andExpect(jsonPath("$.compatibleSpecialtyIds[0]").value(CORNEA.toString()))
                .andExpect(jsonPath("$.compatibleSpecialtyIds.length()").value(1));
        call(HttpMethod.PUT, SERVICES + "/" + id, adminToken,
                serviceBody(RETINA, Set.of(), service.get("code").asText(), renamed, 45))
                .andExpect(status().isOk()).andExpect(jsonPath("$.compatibleSpecialtyIds.length()").value(0));
    }

    @Test
    void updatingToTheSameValuesChangesNothing() throws Exception {
        JsonNode created = createService(RETINA, Set.of(GLAUCOMA));
        String id = created.get("id").asText();
        JsonNode service = read(call(HttpMethod.GET, SERVICES + "/" + id, null, null));

        JsonNode again = read(call(HttpMethod.PUT, SERVICES + "/" + id, adminToken,
                serviceBody(RETINA, Set.of(GLAUCOMA), service.get("code").asText(), service.get("name").asText(), 30))
                .andExpect(status().isOk()));

        assertEquals(service.get("updatedAt").asText(), again.get("updatedAt").asText());
        assertEquals(service.get("updatedAt").asText(),
                read(call(HttpMethod.GET, SERVICES + "/" + id, null, null)).get("updatedAt").asText());
        assertNull(nextEventAfterCreated());
    }

    @Test
    void updateErrorsAreReportedWithTheRightStatus() throws Exception {
        JsonNode first = createService(RETINA, null);
        JsonNode second = createService(RETINA, null);
        String id = second.get("id").asText();

        call(HttpMethod.PUT, SERVICES + "/" + UUID.randomUUID(), adminToken, serviceBody(RETINA, null))
                .andExpect(status().isNotFound());
        call(HttpMethod.PUT, SERVICES + "/" + id, adminToken, serviceBody(RETINA, null, first.get("code").asText(),
                second.get("name").asText(), 30)).andExpect(status().isConflict());
        call(HttpMethod.PUT, SERVICES + "/" + id, adminToken, serviceBody(RETINA, null, second.get("code").asText(),
                second.get("name").asText(), 0)).andExpect(status().isBadRequest());
        call(HttpMethod.PUT, SERVICES + "/" + id, adminToken, serviceBody(UUID.randomUUID(), null, second.get("code").asText(),
                second.get("name").asText(), 30)).andExpect(status().isNotFound());
    }

    @Test
    void anAdministratorDeactivatesAndReactivatesAService() throws Exception {
        String id = createService(RETINA, null).get("id").asText();

        call(HttpMethod.PATCH, SERVICES + "/" + id + "/status", adminToken, "{\"active\":false}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        call(HttpMethod.PATCH, SERVICES + "/" + id + "/status", adminToken, "{\"active\":false}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        call(HttpMethod.PATCH, SERVICES + "/" + id + "/status", adminToken, "{\"active\":true}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(true));
        call(HttpMethod.PATCH, SERVICES + "/" + UUID.randomUUID() + "/status", adminToken, "{\"active\":true}")
                .andExpect(status().isNotFound());
        call(HttpMethod.PATCH, SERVICES + "/" + id + "/status", adminToken, "{}").andExpect(status().isBadRequest());
    }

    // --- audit trail

    @Test
    void everyRealChangeIsAuditedAndNoOpsAreNot() throws Exception {
        JsonNode service = createService(RETINA, null);
        String id = service.get("id").asText();
        String code = service.get("code").asText();
        String name = service.get("name").asText();

        call(HttpMethod.PUT, SERVICES + "/" + id, adminToken, serviceBody(RETINA, null, code, name, 30));
        call(HttpMethod.PUT, SERVICES + "/" + id, adminToken, serviceBody(RETINA, null, code, name, 50));
        call(HttpMethod.PUT, SERVICES + "/" + id, adminToken, serviceBody(RETINA, null, code, name, 50));
        setServiceActive(id, false);
        setServiceActive(id, false);
        setServiceActive(id, true);

        List<String> actions = jdbc.queryForList(
                "SELECT action FROM service_audit_log WHERE service_id = ?::uuid ORDER BY occurred_at, action", String.class, id);
        assertEquals(List.of("ACTIVATED", "CREATED", "DEACTIVATED", "UPDATED"),
                actions.stream().sorted().toList());
        assertEquals(4, actions.size());
        assertNotNull(jdbc.queryForObject("SELECT performed_by FROM service_audit_log WHERE service_id = ?::uuid LIMIT 1",
                String.class, id));
    }

    // --- cache eviction and events

    @Test
    void aServiceChangeEvictsItsCachedKeys() throws Exception {
        JsonNode service = createService(RETINA, null);
        String id = service.get("id").asText();
        for (String key : List.of("catalog:services:active:all", "catalog:service:" + id,
                "catalog:service:" + id + ":specialists", "catalog:specialist:" + UUID.randomUUID() + ":services")) {
            redis.opsForValue().set(key, "[]");
        }
        redis.opsForValue().set("catalog:unrelated", "keep");

        call(HttpMethod.PUT, SERVICES + "/" + id, adminToken,
                serviceBody(RETINA, null, service.get("code").asText(), "Evicting " + UUID.randomUUID(), 30))
                .andExpect(status().isOk());

        assertFalse(hasKey("catalog:services:active:all"));
        assertFalse(hasKey("catalog:service:" + id));
        assertFalse(hasKey("catalog:service:" + id + ":specialists"));
        assertTrue(redis.keys("catalog:specialist:*:services").isEmpty());
        assertTrue(hasKey("catalog:unrelated"));
    }

    @Test
    void aRolledBackOrRejectedChangeEvictsNothingAndPublishesNothing() throws Exception {
        JsonNode existing = createService(RETINA, null);
        nextEvent(2000);
        redis.opsForValue().set("catalog:services:active:all", "[]");

        call(HttpMethod.POST, SERVICES, adminToken, serviceBody(RETINA, null, existing.get("code").asText(),
                "Another " + UUID.randomUUID(), 30)).andExpect(status().isConflict());

        assertTrue(hasKey("catalog:services:active:all"));
        assertNull(nextEvent(700));
    }

    @Test
    void serviceChangesArePublishedAsCatalogEvents() throws Exception {
        JsonNode service = createService(RETINA, Set.of(GLAUCOMA));
        String id = service.get("id").asText();

        Event created = nextEvent(5000);
        assertNotNull(created);
        assertEquals("catalog.service.created", created.routingKey());
        assertEquals(id, created.body().get("service").get("id").asText());
        assertEquals(List.of(GLAUCOMA.toString()), values(created.body().get("service").get("compatibleSpecialtyIds")));
        assertNotNull(created.body().get("eventId"));
        assertNotNull(created.body().get("occurredAt"));

        call(HttpMethod.PUT, SERVICES + "/" + id, adminToken, serviceBody(RETINA, Set.of(GLAUCOMA),
                service.get("code").asText(), service.get("name").asText(), 45)).andExpect(status().isOk());
        Event updated = nextEvent(5000);
        assertEquals("catalog.service.updated", updated.routingKey());
        assertEquals(45, updated.body().get("service").get("durationMinutes").asInt());
        assertEquals(standardPrice().doubleValue(), updated.body().get("service").get("price").asDouble());

        setServiceActive(id, false);
        Event statusChanged = nextEvent(5000);
        assertEquals("catalog.service.status-changed", statusChanged.routingKey());
        assertFalse(statusChanged.body().get("service").get("active").asBoolean());
    }

    @Test
    void theCorrelationIdOfTheRequestTravelsInTheEvent() throws Exception {
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(SERVICES)
                .header("Authorization", "Bearer " + adminToken).header("X-Correlation-Id", "ft-correlation-1")
                .contentType("application/json").content(serviceBody(RETINA, null))).andExpect(status().isCreated())
                .andExpect(header().string("X-Correlation-Id", "ft-correlation-1"));

        assertEquals("ft-correlation-1", nextEvent(5000).body().get("correlationId").asText());
    }

    // --- helpers

    private Event nextEventAfterCreated() throws Exception {
        nextEvent(2000);
        return nextEvent(700);
    }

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
