package org.forafdate.mspatients.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validation;
import java.util.Optional;
import java.util.UUID;
import org.forafdate.mspatients.error.ProfileRequestException;
import org.forafdate.mspatients.repository.PatientProfileRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PatientProfileServiceUnitTest {

    private final PatientTokenVerifier tokens = mock(PatientTokenVerifier.class);
    private final PatientProfileRepository profiles = mock(PatientProfileRepository.class);
    private final PatientProfileService service = new PatientProfileService(
            tokens, profiles, Validation.buildDefaultValidatorFactory().getValidator());

    @Test
    void reportsThatThereIsNoProfileYet() {
        when(profiles.findByAuthAccountId(any())).thenReturn(Optional.empty());

        assertFailure(HttpStatus.NOT_FOUND, "PROFILE_NOT_FOUND", null, () -> service.currentProfile("Bearer abc"));
    }

    @Test
    void rejectsChangesThatAreNotAnObjectOrAreEmpty() {
        assertEditFails("[]", HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST", null);
        assertEditFails("{}", HttpStatus.BAD_REQUEST, "EMPTY_PATCH", null);
    }

    @Test
    void rejectsReadOnlyUnknownAndInvalidFieldsWithoutWriting() {
        assertEditFails("{\"identificationNumber\":\"0100000017\"}",
                HttpStatus.FORBIDDEN, "READ_ONLY_FIELD", "identificationNumber");
        assertEditFails("{\"nickname\":\"Ana\"}", HttpStatus.BAD_REQUEST, "INVALID_FIELD", "nickname");
        assertEditFails("{\"mobileNumber\":12}", HttpStatus.BAD_REQUEST, "INVALID_FIELD", "mobileNumber");
        assertEditFails("{\"mobileNumber\":\"12\"}", HttpStatus.BAD_REQUEST, "INVALID_FIELD", "mobileNumber");
        assertEditFails("{\"contactEmail\":\"not-an-email\"}",
                HttpStatus.BAD_REQUEST, "INVALID_FIELD", "contactEmail");
        verifyNoInteractions(profiles);
    }

    @Test
    void reportsThatThereIsNoProfileToEdit() {
        when(profiles.updateContactDetails(any(), any(), anyBoolean(), any(), anyBoolean(), any()))
                .thenReturn(Optional.empty());
        when(tokens.requirePatientAccount("Bearer abc")).thenReturn(UUID.randomUUID());

        assertEditFails("{\"address\":\"Cotacachi\"}", HttpStatus.NOT_FOUND, "PROFILE_NOT_FOUND", null);
    }

    private void assertEditFails(String json, HttpStatus status, String code, String field) {
        assertFailure(status, code, field, () -> service.editProfile("Bearer abc", parse(json)));
    }

    private static void assertFailure(HttpStatus status, String code, String field, Runnable call) {
        ProfileRequestException failure = assertThrows(ProfileRequestException.class, call::run);

        assertEquals(status, failure.status());
        assertEquals(code, failure.getMessage());
        assertEquals(field, failure.field());
    }

    private static JsonNode parse(String json) {
        try {
            return new ObjectMapper().readTree(json);
        } catch (java.io.IOException exception) {
            throw new IllegalArgumentException(exception);
        }
    }
}
