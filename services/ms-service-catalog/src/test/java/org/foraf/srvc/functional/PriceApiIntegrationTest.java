package org.foraf.srvc.functional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

class PriceApiIntegrationTest extends AbstractApiIntegrationTest {

    private static final String PRICE = "/api/v1/catalog/price";

    private static String priceBody(Object price) {
        return "{\"price\":" + price + "}";
    }

    // --- authentication and authorization

    @Test
    void thePriceRequiresAuthenticationAndAnAdminOrReceptionistRole() throws Exception {
        call(HttpMethod.GET, PRICE, null, null).andExpect(status().isUnauthorized());
        call(HttpMethod.PUT, PRICE, null, priceBody(10)).andExpect(status().isUnauthorized());
        for (String token : List.of(patientToken, ophthalmologistToken, internalToken)) {
            call(HttpMethod.GET, PRICE, token, null).andExpect(status().isForbidden());
            call(HttpMethod.PUT, PRICE, token, priceBody(10)).andExpect(status().isForbidden());
            call(HttpMethod.PUT, PRICE, token, "{}").andExpect(status().isForbidden());
        }
    }

    @Test
    void anAdminAndAReceptionistReadThePrice() throws Exception {
        for (String token : List.of(adminToken, receptionistToken)) {
            call(HttpMethod.GET, PRICE, token, null)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.price").value(standardPrice().doubleValue()))
                    .andExpect(jsonPath("$.updatedBy").isNotEmpty())
                    .andExpect(jsonPath("$.updatedAt").isNotEmpty());
        }
    }

    @Test
    void anotherServiceReadsThePriceOnlyWithTheSharedSecret() throws Exception {
        String internal = "/internal/v1/price";

        mockMvc.perform(get(internal).header("X-Internal-Secret", INTERNAL_SECRET))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amount").value(standardPrice().doubleValue()));
        mockMvc.perform(get(internal).header("X-Internal-Secret", "wrong")).andExpect(status().isUnauthorized());
        mockMvc.perform(get(internal)).andExpect(status().isUnauthorized());
    }

    // --- changing the price

    @Test
    void aReceptionistChangesThePriceAndEveryServiceShowsItAtOnce() throws Exception {
        JsonNode first = createService(RETINA, null);
        JsonNode second = createService(GLAUCOMA, null);
        BigDecimal next = standardPrice().add(BigDecimal.ONE).add(new BigDecimal("0.50"));

        call(HttpMethod.PUT, PRICE, receptionistToken, priceBody(next))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.price").value(next.doubleValue()))
                .andExpect(jsonPath("$.updatedBy").isNotEmpty());

        for (JsonNode service : List.of(first, second)) {
            call(HttpMethod.GET, SERVICES + "/" + service.get("id").asText(), null, null)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.price").value(next.doubleValue()));
        }
        JsonNode list = read(call(HttpMethod.GET, SERVICES, null, null).andExpect(status().isOk()));
        list.forEach(service -> assertEquals(next.doubleValue(), service.get("price").asDouble()));
    }

    @Test
    void anAdminChangesThePriceAndTheNewPriceIsRead() throws Exception {
        BigDecimal next = standardPrice().add(new BigDecimal("2.25"));

        call(HttpMethod.PUT, PRICE, adminToken, priceBody(next)).andExpect(status().isOk());

        assertEquals(0, next.compareTo(standardPrice()));
        assertFalse(jdbc.queryForObject("SELECT updated_by FROM catalog_standard_price WHERE id = 1", String.class).isBlank());
    }

    @Test
    void invalidPricesAreRejectedAndNothingChanges() throws Exception {
        BigDecimal current = standardPrice();

        for (String body : List.of(priceBody(-1), priceBody("99999999.995"), priceBody("100000000"),
                priceBody("10.005"), "{}", "{\"price\":null}", "{\"price\":\"abc\"}", "{ not json")) {
            call(HttpMethod.PUT, PRICE, receptionistToken, body).andExpect(status().isBadRequest());
        }

        assertEquals(0, current.compareTo(standardPrice()));
    }

    @Test
    void theBoundsAreAccepted() throws Exception {
        call(HttpMethod.PUT, PRICE, adminToken, priceBody("99999999.99"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.price").value(99999999.99));
        call(HttpMethod.PUT, PRICE, adminToken, priceBody(0))
                .andExpect(status().isOk()).andExpect(jsonPath("$.price").value(0.0));
    }

    // --- a receptionist only manages the price

    @Test
    void aReceptionistCannotManageServices() throws Exception {
        JsonNode service = createService(RETINA, null);
        String id = service.get("id").asText();

        call(HttpMethod.PATCH, SERVICES + "/" + id + "/status", receptionistToken, "{\"active\":false}")
                .andExpect(status().isForbidden());
    }

    // --- cache

    @Test
    void aRejectedPriceChangeEvictsNothing() throws Exception {
        redis.opsForValue().set("catalog:services:active:all", "[]");

        call(HttpMethod.PUT, PRICE, adminToken, priceBody(-1)).andExpect(status().isBadRequest());

        assertTrue(hasKey("catalog:services:active:all"));
    }

    @Test
    void theMigrationLeavesASinglePriceRow() {
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM catalog_standard_price", Integer.class));
        assertEquals(0, jdbc.queryForObject(
                "SELECT count(*) FROM information_schema.columns WHERE table_name = 'ophthalmic_services' AND column_name = 'price'",
                Integer.class));
    }
}
