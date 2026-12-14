package org.foraf.medp.functional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.UUID;
import org.foraf.medp.infrastructure.client.proto.ServiceSummary;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

class SpecialtyServiceApiIntegrationTest extends AbstractApiIntegrationTest {

    private static final String PATH = "/api/v1/medical-professionals/specialty-services?specialtyIds=";

    @Test
    void returnsTheServicesTheCatalogListsForTheSpecialtiesRelayingTheCallersToken() throws Exception {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        String token = ownerToken(UUID.randomUUID());
        String serviceId = UUID.randomUUID().toString();
        CATALOG_GRPC.services.add(ServiceSummary.newBuilder().setId(serviceId).setCode("RET-EXAM")
                .setName("Examen de retina").setDurationMinutes(30).build());

        JsonNode body = read(call(HttpMethod.GET, PATH + first + "," + second, token, null).andExpect(status().isOk()));

        assertEquals(1, body.size());
        assertEquals(serviceId, body.get(0).get("id").asText());
        assertEquals("Examen de retina", body.get(0).get("name").asText());
        assertEquals(30, body.get(0).get("durationMinutes").asInt());
        assertTrue(CATALOG_GRPC.requests.get(0).containsAll(List.of(first.toString(), second.toString())));
        assertEquals("Bearer " + token, CATALOG_GRPC.authorizations.get(0));
    }

    @Test
    void noSpecialtiesMeansNoServicesWithoutCallingTheCatalog() throws Exception {
        assertEquals(0, read(call(HttpMethod.GET, PATH, adminToken, null).andExpect(status().isOk())).size());
        assertTrue(CATALOG_GRPC.requests.isEmpty());
    }

    @Test
    void isOnlyForAdministratorsAndOphthalmologists() throws Exception {
        call(HttpMethod.GET, PATH + UUID.randomUUID(), patientToken, null).andExpect(status().isForbidden());
        call(HttpMethod.GET, PATH + UUID.randomUUID(), null, null).andExpect(status().isUnauthorized());
        call(HttpMethod.GET, PATH + "retina", adminToken, null).andExpect(status().isBadRequest());
        assertTrue(CATALOG_GRPC.requests.isEmpty());
    }

    @Test
    void anUnavailableCatalogIsRetriedAndReportedAsServiceUnavailable() throws Exception {
        CATALOG_GRPC.unavailable = true;

        call(HttpMethod.GET, PATH + UUID.randomUUID(), adminToken, null).andExpect(status().isServiceUnavailable());

        assertEquals(3, CATALOG_GRPC.requests.size());
    }
}
