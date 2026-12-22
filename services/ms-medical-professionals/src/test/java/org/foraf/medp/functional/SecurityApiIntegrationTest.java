package org.foraf.medp.functional;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.servlet.http.Cookie;
import java.util.UUID;
import org.foraf.medp.testsupport.AuthStub;
import org.foraf.medp.testsupport.TestJwtKeys;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Who may call what: the role claim as MS-Auth issues it, the session cookie, and the refusals. */
class SecurityApiIntegrationTest extends AbstractApiIntegrationTest {

    private static String token(String role) {
        return TestJwtKeys.token(UUID.randomUUID(), role);
    }

    @Test
    void acceptsTheAdministratorRoleAsMsAuthIssuesIt() throws Exception {
        call(HttpMethod.POST, SPECIALISTS, token("ADMINISTRATOR"),
                specialistBody(UUID.randomUUID(), uniqueLicense(), createSpecialty()))
                .andExpect(status().isCreated());
        call(HttpMethod.GET, SPECIALISTS, token("ADMINISTRATOR"), null).andExpect(status().isOk());
    }

    @Test
    void readsTheTokenFromTheSessionCookie() throws Exception {
        mockMvc.perform(MockMvcRequestBuilders.get(SPECIALISTS).cookie(new Cookie("foraf_session", adminToken)))
                .andExpect(status().isOk());
    }

    @Test
    void refusesRolesThatDoNotBelongToThisService() throws Exception {
        for (String role : new String[] {"RECEPTIONIST", "PATIENT", "SOMETHING_ELSE"}) {
            call(HttpMethod.GET, SPECIALISTS, token(role), null).andExpect(status().isForbidden());
            call(HttpMethod.GET, SPECIALISTS + "/availability-stream", token(role), null)
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void refusesCallsWithoutAValidToken() throws Exception {
        call(HttpMethod.GET, SPECIALISTS, null, null).andExpect(status().isUnauthorized());
        call(HttpMethod.GET, SPECIALISTS, TestJwtKeys.expiredToken(UUID.randomUUID(), "ADMIN"), null)
                .andExpect(status().isUnauthorized());
        call(HttpMethod.GET, SPECIALISTS, TestJwtKeys.tokenSignedWithAnotherKey(UUID.randomUUID(), "ADMIN"), null)
                .andExpect(status().isUnauthorized());
    }

    @Test
    void refusesASessionSignedOutOfMsAuthOnEveryEntryPoint() throws Exception {
        String signedOut = token("ADMINISTRATOR");
        String other = token("ADMINISTRATOR");
        call(HttpMethod.GET, SPECIALISTS, signedOut, null).andExpect(status().isOk());

        AuthStub.INSTANCE.revoke(signedOut);

        call(HttpMethod.GET, SPECIALISTS, signedOut, null).andExpect(status().isUnauthorized());
        call(HttpMethod.GET, SPECIALISTS + "/availability-stream", signedOut, null).andExpect(status().isUnauthorized());
        mockMvc.perform(MockMvcRequestBuilders.get(SPECIALISTS).cookie(new Cookie("foraf_session", signedOut)))
                .andExpect(status().isUnauthorized());
        call(HttpMethod.GET, SPECIALISTS, other, null).andExpect(status().isOk());
    }

    @Test
    void refusesEveryTokenWhileMsAuthCannotAnswer() throws Exception {
        String token = token("ADMINISTRATOR");
        AuthStub.INSTANCE.failWith(503);

        call(HttpMethod.GET, SPECIALISTS, token, null).andExpect(status().isServiceUnavailable());

        AuthStub.INSTANCE.reset();
        call(HttpMethod.GET, SPECIALISTS, token, null).andExpect(status().isOk());
    }

    @Test
    void keepsTheAgendaAndTheDirectoryStatusFromWhoeverMayNotTouchThem() throws Exception {
        JsonNode specialist = createSpecialist(UUID.randomUUID());
        String path = SPECIALISTS + "/" + specialist.get("id").asText();

        call(HttpMethod.GET, path + "/schedules", patientToken, null).andExpect(status().isForbidden());
        call(HttpMethod.GET, path + "/blocks", patientToken, null).andExpect(status().isForbidden());
        call(HttpMethod.PATCH, path + "/status", token("OPHTHALMOLOGIST"), "{\"status\":\"INACTIVE\"}")
                .andExpect(status().isForbidden());
    }
}
