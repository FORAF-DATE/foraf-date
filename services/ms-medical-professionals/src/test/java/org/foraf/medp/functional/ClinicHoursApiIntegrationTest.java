package org.foraf.medp.functional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.foraf.medp.testsupport.TestJwtKeys;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

class ClinicHoursApiIntegrationTest extends AbstractApiIntegrationTest {

    private static final String PATH = "/api/v1/medical-professionals/clinic-hours";

    @AfterEach
    void restoreTheHours() throws Exception {
        call(HttpMethod.PUT, PATH, adminToken, hours("08:00", "15:00")).andExpect(status().isOk());
    }

    private static String hours(String opening, String closing) {
        return "{\"opening\":\"%s\",\"closing\":\"%s\"}".formatted(opening, closing);
    }

    @Test
    void staffReadTheHoursAndOnlyTheAdministratorChangesThem() throws Exception {
        String receptionist = TestJwtKeys.token(UUID.randomUUID(), "RECEPTIONIST");

        call(HttpMethod.GET, PATH, receptionist, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.opening").value("08:00"))
                .andExpect(jsonPath("$.closing").value("15:00"));
        call(HttpMethod.PUT, PATH, receptionist, hours("09:00", "18:00")).andExpect(status().isForbidden());
        call(HttpMethod.GET, PATH, patientToken, null).andExpect(status().isForbidden());
        call(HttpMethod.PUT, PATH, adminToken, hours("18:00", "09:00")).andExpect(status().isBadRequest());
    }

    @Test
    void newHoursMoveTheSchedulesAndAreWhatCanBeSavedFromThenOn() throws Exception {
        String specialist = createSpecialist(UUID.randomUUID()).get("id").asText();
        String schedules = SPECIALISTS + "/" + specialist + "/schedules";

        call(HttpMethod.PUT, PATH, adminToken, hours("09:00", "18:00")).andExpect(status().isOk());

        var moved = read(call(HttpMethod.GET, schedules, adminToken, null)).get("schedules");
        assertEquals(5, moved.size());
        assertEquals("09:00:00", moved.get(0).get("startTime").asText());
        assertEquals("18:00:00", moved.get(0).get("endTime").asText());
        call(HttpMethod.PUT, schedules, adminToken,
                "{\"schedules\":[{\"dayOfWeek\":1,\"startTime\":\"16:00\",\"endTime\":\"18:00\"}]}")
                .andExpect(status().isOk());
        call(HttpMethod.PUT, schedules, adminToken,
                "{\"schedules\":[{\"dayOfWeek\":1,\"startTime\":\"08:00\",\"endTime\":\"10:00\"}]}")
                .andExpect(status().isBadRequest());
    }
}
