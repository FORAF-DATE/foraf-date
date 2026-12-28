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
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.foraf.srvc.testsupport.AuthStub;
import org.foraf.srvc.testsupport.TestJwtKeys;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

class ServiceApiIntegrationTest extends AbstractApiIntegrationTest {

    // --- authentication and roles

    @Test
    void theStatusChangeRequiresAnAdministrator() throws Exception {
        String id = createService(RETINA, null).get("id").asText();

        call(HttpMethod.PATCH, SERVICES + "/" + id + "/status", null, "{\"active\":false}").andExpect(status().isUnauthorized());
        for (String token : List.of(receptionistToken, patientToken, ophthalmologistToken, internalToken)) {
            call(HttpMethod.PATCH, SERVICES + "/" + id + "/status", token, "{\"active\":false}")
                    .andExpect(status().isForbidden());
        }
        assertTrue(read(call(HttpMethod.GET, SERVICES, null, null)).toString().contains(id));
    }

    @Test
    void invalidTokensAreRejectedWithUnauthorized() throws Exception {
        String id = createService(RETINA, null).get("id").asText();
        for (String token : List.of(TestJwtKeys.expiredToken("ADMINISTRATOR"),
                TestJwtKeys.tokenSignedWithAnotherKey("ADMINISTRATOR"), TestJwtKeys.wrongAudienceToken("ADMINISTRATOR"),
                "not-a-jwt")) {
            call(HttpMethod.PATCH, SERVICES + "/" + id + "/status", token, "{\"active\":false}")
                    .andExpect(status().isUnauthorized());
        }
    }

    @Test
    void theSessionCookieIsAcceptedInPlaceOfTheAuthorizationHeader() throws Exception {
        String id = createService(RETINA, null).get("id").asText();

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch(SERVICES + "/" + id + "/status")
                        .cookie(new jakarta.servlet.http.Cookie("foraf_session", adminToken))
                        .contentType("application/json").content("{\"active\":false}"))
                .andExpect(status().isOk());
    }

    @Test
    void aSessionSignedOutOfMsAuthIsRefusedEvenOnPublicReadsAndTheStream() throws Exception {
        String signedOut = TestJwtKeys.token("ADMINISTRATOR");
        call(HttpMethod.GET, SERVICES, signedOut, null).andExpect(status().isOk());

        AuthStub.INSTANCE.revoke(signedOut);

        call(HttpMethod.GET, SERVICES, signedOut, null).andExpect(status().isUnauthorized());
        call(HttpMethod.GET, "/api/v1/catalog/price", signedOut, null).andExpect(status().isUnauthorized());
        call(HttpMethod.GET, "/api/v1/catalog/price/stream", signedOut, null).andExpect(status().isUnauthorized());
        call(HttpMethod.GET, "/api/v1/services/stream", signedOut, null).andExpect(status().isUnauthorized());
        call(HttpMethod.GET, SERVICES, adminToken, null).andExpect(status().isOk());
    }

    @Test
    void everyTokenIsRefusedWhileMsAuthCannotAnswerAndNothingIsCached() throws Exception {
        AuthStub.INSTANCE.failWith(503);

        call(HttpMethod.GET, SERVICES, adminToken, null).andExpect(status().isServiceUnavailable());

        AuthStub.INSTANCE.reset();
        call(HttpMethod.GET, SERVICES, adminToken, null).andExpect(status().isOk());
        call(HttpMethod.GET, SERVICES, null, null).andExpect(status().isOk());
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
        }
        assertTrue(ids(read(call(HttpMethod.GET, SERVICES, adminToken, null))).contains(inactive.get("id").asText()));
    }

    @Test
    void aServiceIsReadByIdAndInactiveOnesAreHiddenFromEveryoneButAdministrators() throws Exception {
        JsonNode active = createService(RETINA, null);
        JsonNode inactive = createService(RETINA, null);
        setServiceActive(inactive.get("id").asText(), false);

        for (String token : new String[] {null, patientToken, receptionistToken, ophthalmologistToken}) {
            call(HttpMethod.GET, SERVICES + "/" + active.get("id").asText(), token, null).andExpect(status().isOk());
            call(HttpMethod.GET, SERVICES + "/" + inactive.get("id").asText(), token, null).andExpect(status().isNotFound());
        }
        call(HttpMethod.GET, SERVICES + "/" + inactive.get("id").asText(), adminToken, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
        call(HttpMethod.GET, SERVICES + "/" + UUID.randomUUID(), null, null).andExpect(status().isNotFound());
        call(HttpMethod.GET, SERVICES + "/not-a-uuid", null, null).andExpect(status().isBadRequest());
    }

    @Test
    void anotherServiceReadsADeactivatedServiceWithTheSharedSecretOnly() throws Exception {
        String id = createService(RETINA, null).get("id").asText();
        setServiceActive(id, false);
        String internal = "/internal/v1/services/" + id;

        mockMvc.perform(get(internal).header("X-Internal-Secret", INTERNAL_SECRET))
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        mockMvc.perform(get(internal)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(internal).header("X-Internal-Secret", "wrong")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/internal/v1/services/" + UUID.randomUUID()).header("X-Internal-Secret", INTERNAL_SECRET))
                .andExpect(status().isNotFound());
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

    // --- changing status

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
        call(HttpMethod.PATCH, SERVICES + "/not-a-uuid/status", adminToken, "{\"active\":true}")
                .andExpect(status().isBadRequest());
    }

    // --- cache eviction and events

    @Test
    void aStatusChangeEvictsTheCachedSpecialistsOfThatServiceOnly() throws Exception {
        String id = createService(RETINA, null).get("id").asText();
        String other = createService(RETINA, null).get("id").asText();
        redis.opsForValue().set("catalog:service:" + id + ":specialists", "[]");
        redis.opsForValue().set("catalog:service:" + other + ":specialists", "[]");
        redis.opsForValue().set("catalog:unrelated", "keep");

        setServiceActive(id, false);

        assertFalse(hasKey("catalog:service:" + id + ":specialists"));
        assertTrue(hasKey("catalog:service:" + other + ":specialists"));
        assertTrue(hasKey("catalog:unrelated"));
    }

    @Test
    void aRejectedChangeEvictsNothingAndPublishesNothing() throws Exception {
        String id = createService(RETINA, null).get("id").asText();
        redis.opsForValue().set("catalog:service:" + id + ":specialists", "[]");

        call(HttpMethod.PATCH, SERVICES + "/" + id + "/status", adminToken, "{}").andExpect(status().isBadRequest());
        call(HttpMethod.PATCH, SERVICES + "/" + id + "/status", adminToken, "{\"active\":true}").andExpect(status().isOk());

        assertTrue(hasKey("catalog:service:" + id + ":specialists"));
        assertNull(nextEvent(700));
    }

    @Test
    void statusChangesArePublishedAsCatalogEvents() throws Exception {
        JsonNode service = createService(RETINA, Set.of(GLAUCOMA));
        String id = service.get("id").asText();

        setServiceActive(id, false);

        Event statusChanged = nextEvent(5000);
        assertNotNull(statusChanged);
        assertEquals("catalog.service.status-changed", statusChanged.routingKey());
        assertEquals(id, statusChanged.body().get("service").get("id").asText());
        assertEquals(List.of(GLAUCOMA.toString()), values(statusChanged.body().get("service").get("compatibleSpecialtyIds")));
        assertFalse(statusChanged.body().get("service").get("active").asBoolean());
        assertEquals(standardPrice().doubleValue(), statusChanged.body().get("service").get("price").asDouble());
        assertNotNull(statusChanged.body().get("eventId"));
        assertNotNull(statusChanged.body().get("occurredAt"));
    }

    @Test
    void theCorrelationIdOfTheRequestTravelsInTheEvent() throws Exception {
        String id = createService(RETINA, null).get("id").asText();

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch(SERVICES + "/" + id + "/status")
                .header("Authorization", "Bearer " + adminToken).header("X-Correlation-Id", "ft-correlation-1")
                .contentType("application/json").content("{\"active\":false}")).andExpect(status().isOk())
                .andExpect(header().string("X-Correlation-Id", "ft-correlation-1"));

        assertEquals("ft-correlation-1", nextEvent(5000).body().get("correlationId").asText());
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
