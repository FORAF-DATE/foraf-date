package org.foraf.srvc.functional;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/** The live price stream: a committed price change reaches the open staff screens, through Redis. */
class PriceStreamApiIntegrationTest extends AbstractApiIntegrationTest {

    private static final String PRICE = "/api/v1/catalog/price";
    private static final String STREAM = PRICE + "/stream";

    @Test
    void onlyAdministrationAndReceptionMayFollowThePrice() throws Exception {
        call(HttpMethod.GET, STREAM, null, null).andExpect(status().isUnauthorized());
        for (String token : List.of(patientToken, ophthalmologistToken, internalToken)) {
            call(HttpMethod.GET, STREAM, token, null).andExpect(status().isForbidden());
        }
    }

    @Test
    void tellsEveryOpenScreenThatThePriceChanged() throws Exception {
        MockHttpServletResponse admin = open(adminToken);
        MockHttpServletResponse reception = open(receptionistToken);
        assertTrue(admin.getContentAsString().contains(":connected"));

        BigDecimal next = standardPrice().add(BigDecimal.ONE);
        call(HttpMethod.PUT, PRICE, adminToken, "{\"price\":" + next + "}").andExpect(status().isOk());

        awaitUpdate(admin);
        awaitUpdate(reception);
    }

    private MockHttpServletResponse open(String token) throws Exception {
        return mockMvc.perform(MockMvcRequestBuilders.get(STREAM).header("Authorization", "Bearer " + token))
                .andExpect(request().asyncStarted())
                .andReturn().getResponse();
    }

    /** The update travels through Redis, so it arrives a moment after the request that caused it. */
    private static void awaitUpdate(MockHttpServletResponse response) throws Exception {
        Instant deadline = Instant.now().plusSeconds(10);
        while (!response.getContentAsString().contains("event:price-update")) {
            assertTrue(Instant.now().isBefore(deadline), "No price update arrived on the stream");
            Thread.sleep(50);
        }
    }
}
