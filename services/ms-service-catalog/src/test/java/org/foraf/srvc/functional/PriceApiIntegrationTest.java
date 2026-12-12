package org.foraf.srvc.functional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

class PriceApiIntegrationTest extends AbstractApiIntegrationTest {

    private static final String PRICE = "/api/v1/catalog/price";

    private static String priceBody(Object price) {
        return "{\"price\":" + price + "}";
    }

    private int historyRows() {
        return jdbc.queryForObject("SELECT count(*) FROM catalog_price_history", Integer.class);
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
    void anAdminChangesThePriceAndTheChangeIsKeptInTheHistory() throws Exception {
        BigDecimal previous = standardPrice();
        BigDecimal next = previous.add(new BigDecimal("2.25"));
        int before = historyRows();

        call(HttpMethod.PUT, PRICE, adminToken, priceBody(next)).andExpect(status().isOk());

        assertEquals(before + 1, historyRows());
        Map<String, Object> last = jdbc.queryForMap(
                "SELECT previous_price, new_price, performed_by FROM catalog_price_history ORDER BY occurred_at DESC LIMIT 1");
        assertEquals(0, previous.compareTo((BigDecimal) last.get("previous_price")));
        assertEquals(0, next.compareTo((BigDecimal) last.get("new_price")));
        assertFalse(String.valueOf(last.get("performed_by")).isBlank());
    }

    @Test
    void repeatingTheCurrentPriceWritesNoHistory() throws Exception {
        BigDecimal current = standardPrice();
        int before = historyRows();

        call(HttpMethod.PUT, PRICE, receptionistToken, priceBody(current)).andExpect(status().isOk());

        assertEquals(before, historyRows());
    }

    @Test
    void invalidPricesAreRejectedAndNothingChanges() throws Exception {
        BigDecimal current = standardPrice();
        int before = historyRows();

        for (String body : List.of(priceBody(-1), priceBody("99999999.995"), priceBody("100000000"),
                priceBody("10.005"), "{}", "{\"price\":null}", "{\"price\":\"abc\"}", "{ not json")) {
            call(HttpMethod.PUT, PRICE, receptionistToken, body).andExpect(status().isBadRequest());
        }

        assertEquals(0, current.compareTo(standardPrice()));
        assertEquals(before, historyRows());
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

        call(HttpMethod.POST, SERVICES, receptionistToken, serviceBody(RETINA, null)).andExpect(status().isForbidden());
        call(HttpMethod.PUT, SERVICES + "/" + id, receptionistToken, serviceBody(RETINA, null))
                .andExpect(status().isForbidden());
        call(HttpMethod.PATCH, SERVICES + "/" + id + "/status", receptionistToken, "{\"active\":false}")
                .andExpect(status().isForbidden());
    }

    // --- cache

    @Test
    void aPriceChangeEvictsTheCachedServices() throws Exception {
        JsonNode service = createService(RETINA, null);
        String id = service.get("id").asText();
        for (String key : List.of("catalog:services:active:all", "catalog:service:" + id)) {
            redis.opsForValue().set(key, "[]");
        }
        redis.opsForValue().set("catalog:service:" + id + ":specialists", "[]");
        redis.opsForValue().set("catalog:unrelated", "keep");

        call(HttpMethod.PUT, PRICE, adminToken, priceBody(standardPrice().add(BigDecimal.TEN)))
                .andExpect(status().isOk());

        assertTrue(eventually(() -> !hasKey("catalog:services:active:all")));
        assertFalse(hasKey("catalog:service:" + id));
        assertTrue(hasKey("catalog:service:" + id + ":specialists"));
        assertTrue(hasKey("catalog:unrelated"));
    }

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
