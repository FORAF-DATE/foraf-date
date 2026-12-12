package org.foraf.medp.functional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.UUID;
import org.foraf.medp.testsupport.TestJwtKeys;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

class SpecialistApiIntegrationTest extends AbstractApiIntegrationTest {

    // --- authentication

    @Test
    void rejectsRequestsWithoutAValidToken() throws Exception {
        UUID someUser = UUID.randomUUID();

        call(HttpMethod.GET, SPECIALISTS, null, null).andExpect(status().isUnauthorized());
        call(HttpMethod.GET, SPECIALISTS, "not-a-jwt", null).andExpect(status().isUnauthorized());
        call(HttpMethod.GET, SPECIALISTS, TestJwtKeys.expiredToken(someUser, "ADMIN"), null)
                .andExpect(status().isUnauthorized());
        call(HttpMethod.GET, SPECIALISTS, TestJwtKeys.tokenSignedWithAnotherKey(someUser, "ADMIN"), null)
                .andExpect(status().isUnauthorized());
        call(HttpMethod.GET, SPECIALISTS, TestJwtKeys.wrongAudienceToken(someUser, "ADMIN"), null)
                .andExpect(status().isUnauthorized());
        call(HttpMethod.POST, SPECIALISTS, null, "{}").andExpect(status().isUnauthorized());
    }

    @Test
    void aTokenWithoutARecognizedRoleIsForbidden() throws Exception {
        call(HttpMethod.GET, SPECIALISTS, TestJwtKeys.token(UUID.randomUUID(), "RECEPTIONIST"), null)
                .andExpect(status().isForbidden());
    }

    // --- registration

    @Test
    void anAdminRegistersAnActiveSpecialist() throws Exception {
        UUID specialty = createSpecialty();
        UUID authUser = UUID.randomUUID();
        String license = uniqueLicense().toLowerCase();

        JsonNode created = read(call(HttpMethod.POST, SPECIALISTS, adminToken,
                specialistBody(authUser, license, specialty))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location")));

        assertEquals("ACTIVE", created.get("status").asText());
        assertEquals(license.toUpperCase(), created.get("professionalLicenseNumber").asText());
        assertEquals(authUser.toString(), created.get("authUserId").asText());
        assertEquals(specialty.toString(), created.get("specialties").get(0).get("id").asText());
        call(HttpMethod.GET, SPECIALISTS + "/" + created.get("id").asText(), adminToken, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Valeria Mendoza"));
    }

    @Test
    void aDuplicatedLicenseNumberIsRejectedWithoutChangingTheExistingProfile() throws Exception {
        UUID specialty = createSpecialty();
        String license = uniqueLicense();
        JsonNode original = read(call(HttpMethod.POST, SPECIALISTS, adminToken,
                specialistBody(UUID.randomUUID(), license, specialty)).andExpect(status().isCreated()));

        call(HttpMethod.POST, SPECIALISTS, adminToken,
                specialistBody(UUID.randomUUID(), license.toLowerCase(), specialty))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));

        call(HttpMethod.GET, SPECIALISTS + "/" + original.get("id").asText(), adminToken, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authUserId").value(original.get("authUserId").asText()));
        assertEquals(1, jdbc.queryForObject(
                "SELECT count(*) FROM specialists WHERE professional_license_number = ?", Integer.class, license));
    }

    @Test
    void aSecondProfileForTheSameAuthUserIsRejected() throws Exception {
        UUID specialty = createSpecialty();
        UUID authUser = UUID.randomUUID();
        call(HttpMethod.POST, SPECIALISTS, adminToken, specialistBody(authUser, uniqueLicense(), specialty))
                .andExpect(status().isCreated());

        call(HttpMethod.POST, SPECIALISTS, adminToken, specialistBody(authUser, uniqueLicense(), specialty))
                .andExpect(status().isConflict());
    }

    @Test
    void rejectsInvalidRegistrationPayloads() throws Exception {
        UUID specialty = createSpecialty();

        call(HttpMethod.POST, SPECIALISTS, adminToken, "{}").andExpect(status().isBadRequest());
        call(HttpMethod.POST, SPECIALISTS, adminToken, "not json").andExpect(status().isBadRequest());
        call(HttpMethod.POST, SPECIALISTS, adminToken, """
                {"authUserId":"%s","fullName":"Name","professionalLicenseNumber":"%s","specialtyIds":[]}
                """.formatted(UUID.randomUUID(), uniqueLicense())).andExpect(status().isBadRequest());
        call(HttpMethod.POST, SPECIALISTS, adminToken, """
                {"authUserId":"%s","fullName":"Name","professionalLicenseNumber":"%s","contactEmail":"bad",
                 "specialtyIds":["%s"]}
                """.formatted(UUID.randomUUID(), uniqueLicense(), specialty)).andExpect(status().isBadRequest());
    }

    @Test
    void aSpecialtyThatDoesNotExistIsNotFound() throws Exception {
        call(HttpMethod.POST, SPECIALISTS, adminToken,
                specialistBody(UUID.randomUUID(), uniqueLicense(), UUID.randomUUID()))
                .andExpect(status().isNotFound());
    }

    @Test
    void aPatientCannotRegisterEvenWithAnInvalidBody() throws Exception {
        String valid = specialistBody(UUID.randomUUID(), uniqueLicense(), createSpecialty());

        call(HttpMethod.POST, SPECIALISTS, patientToken, valid).andExpect(status().isForbidden());
        call(HttpMethod.POST, SPECIALISTS, patientToken, "{}").andExpect(status().isForbidden());
    }

    // --- an ophthalmologist registers and edits only their own profile

    private static String ownProfileBody(String license, UUID specialty) {
        return """
                {"fullName":"Diego Leon","professionalLicenseNumber":"%s","contactEmail":"dleon@foraf.org",
                 "specialtyIds":["%s"]}
                """.formatted(license, specialty);
    }

    @Test
    void anOphthalmologistRegistersTheirOwnProfileBoundToTheirAccount() throws Exception {
        UUID account = UUID.randomUUID();
        String token = ownerToken(account);

        JsonNode created = read(call(HttpMethod.POST, SPECIALISTS, token,
                ownProfileBody(uniqueLicense(), createSpecialty()))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location")));

        assertEquals(account.toString(), created.get("authUserId").asText());
        assertEquals("ACTIVE", created.get("status").asText());
        call(HttpMethod.GET, SPECIALISTS + "/" + created.get("id").asText(), token, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Diego Leon"));
    }

    @Test
    void anOphthalmologistMaySendTheirOwnAccountIdButNotAnotherOne() throws Exception {
        UUID account = UUID.randomUUID();
        UUID specialty = createSpecialty();
        String foreignLicense = uniqueLicense();

        call(HttpMethod.POST, SPECIALISTS, ownerToken(UUID.randomUUID()),
                specialistBody(UUID.randomUUID(), foreignLicense, specialty)).andExpect(status().isForbidden());
        assertEquals(0, jdbc.queryForObject(
                "SELECT COUNT(*) FROM specialists WHERE professional_license_number = ?", Integer.class,
                foreignLicense));

        JsonNode created = read(call(HttpMethod.POST, SPECIALISTS, ownerToken(account),
                specialistBody(account, uniqueLicense(), specialty)).andExpect(status().isCreated()));
        assertEquals(account.toString(), created.get("authUserId").asText());
    }

    @Test
    void anOphthalmologistCannotHaveASecondProfileOrAnExistingLicense() throws Exception {
        UUID account = UUID.randomUUID();
        UUID specialty = createSpecialty();
        String license = uniqueLicense();
        call(HttpMethod.POST, SPECIALISTS, ownerToken(account), ownProfileBody(license, specialty))
                .andExpect(status().isCreated());

        call(HttpMethod.POST, SPECIALISTS, ownerToken(account), ownProfileBody(uniqueLicense(), specialty))
                .andExpect(status().isConflict());
        call(HttpMethod.POST, SPECIALISTS, ownerToken(UUID.randomUUID()), ownProfileBody(license, specialty))
                .andExpect(status().isConflict());
    }

    @Test
    void anOphthalmologistRegistrationIsValidatedAndNeedsAnExistingSpecialty() throws Exception {
        String token = ownerToken(UUID.randomUUID());

        call(HttpMethod.POST, SPECIALISTS, token, "{}").andExpect(status().isBadRequest());
        call(HttpMethod.POST, SPECIALISTS, token, ownProfileBody(uniqueLicense(), UUID.randomUUID()))
                .andExpect(status().isNotFound());
    }

    @Test
    void anAdministratorMustNameTheAccountWhenRegistering() throws Exception {
        call(HttpMethod.POST, SPECIALISTS, adminToken, ownProfileBody(uniqueLicense(), createSpecialty()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void anOphthalmologistEditsTheirOwnProfileButNotAnotherOne() throws Exception {
        UUID account = UUID.randomUUID();
        UUID specialty = createSpecialty();
        JsonNode own = createSpecialist(account);
        JsonNode other = createSpecialist(UUID.randomUUID());
        String body = ownProfileBody(uniqueLicense(), specialty);

        call(HttpMethod.PUT, SPECIALISTS + "/" + own.get("id").asText(), ownerToken(account), body)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Diego Leon"))
                .andExpect(jsonPath("$.authUserId").value(account.toString()));

        call(HttpMethod.PUT, SPECIALISTS + "/" + other.get("id").asText(), ownerToken(account), body)
                .andExpect(status().isForbidden());
        call(HttpMethod.GET, SPECIALISTS + "/" + other.get("id").asText(), adminToken, null)
                .andExpect(jsonPath("$.fullName").value("Valeria Mendoza"));
        call(HttpMethod.PUT, SPECIALISTS + "/" + UUID.randomUUID(), ownerToken(account), body)
                .andExpect(status().isNotFound());
    }

    @Test
    void anOphthalmologistCannotChangeTheStatusOfAnySpecialistNotEvenTheirOwn() throws Exception {
        UUID account = UUID.randomUUID();
        JsonNode own = createSpecialist(account);

        call(HttpMethod.PATCH, SPECIALISTS + "/" + own.get("id").asText() + "/status", ownerToken(account),
                "{\"status\":\"INACTIVE\"}").andExpect(status().isForbidden());
        call(HttpMethod.GET, SPECIALISTS + "/" + own.get("id").asText(), adminToken, null)
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    // --- update

    @Test
    void anAdminUpdatesTheProfile() throws Exception {
        JsonNode specialist = createSpecialist(UUID.randomUUID());
        UUID otherSpecialty = createSpecialty();

        call(HttpMethod.PUT, SPECIALISTS + "/" + specialist.get("id").asText(), adminToken, """
                {"fullName":"New Name","professionalLicenseNumber":"%s","specialtyIds":["%s"]}
                """.formatted(uniqueLicense(), otherSpecialty))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("New Name"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.specialties[0].id").value(otherSpecialty.toString()));
    }

    @Test
    void anUpdateWithAnotherSpecialistsLicenseIsRejectedAndKeepsTheProfile() throws Exception {
        JsonNode first = createSpecialist(UUID.randomUUID());
        JsonNode second = createSpecialist(UUID.randomUUID());

        call(HttpMethod.PUT, SPECIALISTS + "/" + second.get("id").asText(), adminToken, """
                {"fullName":"Changed","professionalLicenseNumber":"%s","specialtyIds":["%s"]}
                """.formatted(first.get("professionalLicenseNumber").asText(),
                second.get("specialties").get(0).get("id").asText()))
                .andExpect(status().isConflict());

        call(HttpMethod.GET, SPECIALISTS + "/" + second.get("id").asText(), adminToken, null)
                .andExpect(jsonPath("$.fullName").value("Valeria Mendoza"));
    }

    @Test
    void updatingAnUnknownSpecialistIsNotFoundAndANonAdminIsForbidden() throws Exception {
        UUID specialty = createSpecialty();
        String body = """
                {"fullName":"Name","professionalLicenseNumber":"%s","specialtyIds":["%s"]}
                """.formatted(uniqueLicense(), specialty);

        call(HttpMethod.PUT, SPECIALISTS + "/" + UUID.randomUUID(), adminToken, body)
                .andExpect(status().isNotFound());
        call(HttpMethod.PUT, SPECIALISTS + "/" + UUID.randomUUID(), patientToken, body)
                .andExpect(status().isForbidden());
        call(HttpMethod.PUT, SPECIALISTS + "/" + UUID.randomUUID(), adminToken, "{}")
                .andExpect(status().isBadRequest());
    }

    // --- status management

    @Test
    void deactivatingEvictsTheSpecialistCacheAndPublishesTheStatusEvent() throws Exception {
        JsonNode specialist = createSpecialist(UUID.randomUUID());
        String id = specialist.get("id").asText();
        String other = UUID.randomUUID().toString();
        putSlotsCacheKey(id, "service-1:2026-12-15:2026-12-16");
        putSlotsCacheKey(other, "service-1:2026-12-15:2026-12-16");
        String queue = listenToEvents();

        call(HttpMethod.PATCH, SPECIALISTS + "/" + id + "/status", adminToken, "{\"status\":\"INACTIVE\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INACTIVE"));

        Event event = nextEvent(queue);
        assertNotNull(event);
        assertEquals("medp.specialist.status.changed", event.routingKey());
        assertEquals(id, event.body().get("specialistId").asText());
        assertEquals("INACTIVE", event.body().get("status").asText());
        assertNotNull(event.body().get("changedAt").asText());
        assertFalse(slotsCacheKeyExists(id, "service-1:2026-12-15:2026-12-16"));
        assertTrue(slotsCacheKeyExists(other, "service-1:2026-12-15:2026-12-16"));
    }

    @Test
    void repeatingTheCurrentStatusEmitsNoEventAndKeepsTheCache() throws Exception {
        JsonNode specialist = createSpecialist(UUID.randomUUID());
        String id = specialist.get("id").asText();
        putSlotsCacheKey(id, "service-1:from:to");
        String queue = listenToEvents();

        call(HttpMethod.PATCH, SPECIALISTS + "/" + id + "/status", adminToken, "{\"status\":\"ACTIVE\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        assertTrue(noEventArrives(queue));
        assertTrue(slotsCacheKeyExists(id, "service-1:from:to"));
    }

    @Test
    void statusChangesRequireAnAdminAndAValidStatus() throws Exception {
        JsonNode specialist = createSpecialist(UUID.randomUUID());
        String path = SPECIALISTS + "/" + specialist.get("id").asText() + "/status";

        call(HttpMethod.PATCH, path, patientToken, "{\"status\":\"INACTIVE\"}").andExpect(status().isForbidden());
        call(HttpMethod.PATCH, path, ownerToken(UUID.randomUUID()), "{\"status\":\"INACTIVE\"}")
                .andExpect(status().isForbidden());
        call(HttpMethod.PATCH, path, adminToken, "{\"status\":\"FOO\"}").andExpect(status().isBadRequest());
        call(HttpMethod.PATCH, path, adminToken, "{}").andExpect(status().isBadRequest());
        call(HttpMethod.PATCH, SPECIALISTS + "/" + UUID.randomUUID() + "/status", adminToken,
                "{\"status\":\"INACTIVE\"}").andExpect(status().isNotFound());
    }

    // --- directory queries

    @Test
    void aPatientOnlySeesActiveSpecialistsWhileAnAdminSeesEveryone() throws Exception {
        UUID specialty = createSpecialty();
        JsonNode active = read(call(HttpMethod.POST, SPECIALISTS, adminToken,
                specialistBody(UUID.randomUUID(), uniqueLicense(), specialty)).andExpect(status().isCreated()));
        JsonNode inactive = read(call(HttpMethod.POST, SPECIALISTS, adminToken,
                specialistBody(UUID.randomUUID(), uniqueLicense(), specialty)).andExpect(status().isCreated()));
        call(HttpMethod.PATCH, SPECIALISTS + "/" + inactive.get("id").asText() + "/status", adminToken,
                "{\"status\":\"INACTIVE\"}").andExpect(status().isOk());
        String filter = "?specialtyId=" + specialty;

        assertEquals(2, read(call(HttpMethod.GET, SPECIALISTS + filter, adminToken, null)
                .andExpect(status().isOk())).size());
        JsonNode forPatient = read(call(HttpMethod.GET, SPECIALISTS + filter, patientToken, null));
        assertEquals(1, forPatient.size());
        assertEquals(active.get("id").asText(), forPatient.get(0).get("id").asText());
        assertEquals(1, read(call(HttpMethod.GET, SPECIALISTS + filter + "&status=INACTIVE", adminToken, null))
                .size());
        assertEquals(inactive.get("id").asText(), read(call(HttpMethod.GET,
                SPECIALISTS + filter + "&status=INACTIVE", adminToken, null)).get(0).get("id").asText());
        assertEquals(1, read(call(HttpMethod.GET, SPECIALISTS + filter + "&status=INACTIVE", patientToken, null))
                .size());
    }

    @Test
    void anOphthalmologistCannotListTheDirectoryOrReadAnotherSpecialist() throws Exception {
        UUID account = UUID.randomUUID();
        JsonNode own = createSpecialist(account);
        JsonNode other = createSpecialist(UUID.randomUUID());
        String token = ownerToken(account);

        call(HttpMethod.GET, SPECIALISTS, token, null).andExpect(status().isForbidden());
        call(HttpMethod.GET, SPECIALISTS + "/" + other.get("id").asText(), token, null)
                .andExpect(status().isForbidden());
        call(HttpMethod.GET, SPECIALISTS + "/" + own.get("id").asText(), token, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authUserId").value(account.toString()));
    }

    @Test
    void anOphthalmologistReadsTheirOwnProfileThroughMeEvenWhenInactive() throws Exception {
        UUID account = UUID.randomUUID();
        JsonNode own = createSpecialist(account);
        createSpecialist(UUID.randomUUID());
        call(HttpMethod.PATCH, SPECIALISTS + "/" + own.get("id").asText() + "/status", adminToken,
                "{\"status\":\"INACTIVE\"}").andExpect(status().isOk());

        call(HttpMethod.GET, SPECIALISTS + "/me", ownerToken(account), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(own.get("id").asText()))
                .andExpect(jsonPath("$.status").value("INACTIVE"))
                .andExpect(jsonPath("$.specialties").isNotEmpty());
    }

    @Test
    void meIsNotFoundWithoutAProfileAndForbiddenToOtherRoles() throws Exception {
        call(HttpMethod.GET, SPECIALISTS + "/me", ownerToken(UUID.randomUUID()), null)
                .andExpect(status().isNotFound());
        call(HttpMethod.GET, SPECIALISTS + "/me", adminToken, null).andExpect(status().isForbidden());
        call(HttpMethod.GET, SPECIALISTS + "/me", patientToken, null).andExpect(status().isForbidden());
        call(HttpMethod.GET, SPECIALISTS + "/me", null, null).andExpect(status().isUnauthorized());
    }

    @Test
    void aPatientCannotSeeAnInactiveSpecialistByIdButAnAdminCan() throws Exception {
        JsonNode specialist = createSpecialist(UUID.randomUUID());
        String path = SPECIALISTS + "/" + specialist.get("id").asText();
        call(HttpMethod.PATCH, path + "/status", adminToken, "{\"status\":\"INACTIVE\"}")
                .andExpect(status().isOk());

        call(HttpMethod.GET, path, patientToken, null).andExpect(status().isNotFound());
        call(HttpMethod.GET, path, adminToken, null).andExpect(status().isOk());
    }

    @Test
    void aMissingOrMalformedIdIsReportedProperly() throws Exception {
        call(HttpMethod.GET, SPECIALISTS + "/" + UUID.randomUUID(), adminToken, null)
                .andExpect(status().isNotFound());
        call(HttpMethod.GET, SPECIALISTS + "/not-a-uuid", adminToken, null).andExpect(status().isBadRequest());
    }
}
