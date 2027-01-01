package org.foraf.appt.functional;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

/** The internal reads MS-Medical-Records makes. */
class ClinicalRoutesApiIntegrationTest extends AbstractApiIntegrationTest {

    private static final String INTERNAL = "/internal/v1/appointments";

    @Test
    void tellsTheOwnersOfAnAppointmentAndTheHistoryOfItsPatient() throws Exception {
        UUID id = confirmed(slotIn(Duration.ofDays(3)));

        Answer context = internal(INTERNAL + "/" + id + "/clinical-context", INTERNAL_SECRET);
        assertEquals(200, context.status());
        assertEquals(patientId.toString(), context.text("patientId"));
        assertEquals(specialistId.toString(), context.text("specialistId"));
        assertEquals("CONFIRMED", context.text("status"));
        Answer history = internal(INTERNAL + "/clinical-history?patientId=" + patientId, INTERNAL_SECRET);
        assertEquals(id.toString(), history.body().path(0).path("appointmentId").asText());
    }

    @Test
    void refusesACallerWithoutTheSecret() throws Exception {
        UUID id = confirmed(slotIn(Duration.ofDays(3)));

        assertEquals(401, internal(INTERNAL + "/" + id + "/clinical-context", "wrong").status());
        assertEquals(401, internal(INTERNAL + "/clinical-history?patientId=" + patientId, null).status());
    }

    private Answer internal(String path, String secret) throws Exception {
        var request = request(HttpMethod.GET, path, null);
        if (secret != null) {
            request.header("X-Internal-Secret", secret);
        }
        return call(request);
    }
}
