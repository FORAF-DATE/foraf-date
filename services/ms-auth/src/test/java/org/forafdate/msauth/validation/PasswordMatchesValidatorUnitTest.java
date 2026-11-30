package org.forafdate.msauth.validation;

import org.forafdate.msauth.dto.PatientRegistrationRequest;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PasswordMatchesValidatorUnitTest {

    private final PasswordMatchesValidator validator = new PasswordMatchesValidator();

    @Test
    void acceptsMatchingPasswords() {
        var request = new PatientRegistrationRequest(
                "ana.vera", "Correct Horse 27", "Correct Horse 27");

        assertTrue(validator.isValid(request, null));
    }

    @Test
    void rejectsDifferentPasswords() {
        var request = new PatientRegistrationRequest(
                "ana.vera", "Correct Horse 27", "Different Password 28");

        assertFalse(validator.isValid(request, null));
    }

    @Test
    void leavesMissingPasswordValuesToTheirFieldConstraints() {
        assertTrue(validator.isValid(new PatientRegistrationRequest("ana.vera", null, "confirmation"), null));
        assertTrue(validator.isValid(new PatientRegistrationRequest("ana.vera", "password", null), null));
        assertTrue(validator.isValid(null, null));
    }
}
