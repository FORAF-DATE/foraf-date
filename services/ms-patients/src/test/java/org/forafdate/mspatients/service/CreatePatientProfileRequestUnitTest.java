package org.forafdate.mspatients.service;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.util.Set;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CreatePatientProfileRequestUnitTest {

    private static ValidatorFactory validatorFactory;
    private static Validator validator;

    @BeforeAll
    static void setUpValidator() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
        validator = validatorFactory.getValidator();
    }

    @AfterAll
    static void closeValidatorFactory() {
        validatorFactory.close();
    }

    @Test
    void acceptsAValidPatientProfileRequest() {
        var request = new CreatePatientProfileRequest(
                "Ana María Vera", "0100000017", "1996-08-12", "0991234567", "ana@gmail.com", "Quito");

        assertTrue(validator.validate(request).isEmpty());
    }

    @Test
    void rejectsBlankRequiredFields() {
        var request = new CreatePatientProfileRequest(
                " ", " ", " ", " ", " ", null);

        var violations = validator.validate(request);

        assertEquals(Set.of("fullName", "identificationNumber", "birthDate", "mobileNumber", "contactEmail"),
                violations.stream().map(violation -> violation.getPropertyPath().toString())
                        .collect(java.util.stream.Collectors.toSet()));
        assertTrue(violations.stream().allMatch(violation -> "REQUIRED".equals(violation.getMessage())));
    }

    @Test
    void rejectsInvalidNameDateMobileAndEmail() {
        assertHasInvalidField(new CreatePatientProfileRequest(
                "Ana123", "0100000017", "1996-08-12", "0991234567", "ana@gmail.com", null), "fullName");
        assertHasInvalidField(new CreatePatientProfileRequest(
                "Ana Vera", "0100000017", "1996/08/12", "0991234567", "ana@gmail.com", null), "birthDate");
        assertHasInvalidField(new CreatePatientProfileRequest(
                "Ana Vera", "0100000017", "1996-08-12", "0891234567", "ana@gmail.com", null), "mobileNumber");
        assertHasInvalidField(new CreatePatientProfileRequest(
                "Ana Vera", "0100000017", "1996-08-12", "0991234567", "ana@example", null), "contactEmail");
    }

    @Test
    void acceptsAndNormalizesSupportedProviders() {
        for (String domain : java.util.List.of("gmail.com", "hotmail.com", "outlook.com")) {
            var request = new CreatePatientProfileRequest(
                    "Ana Vera", "0100000017", "1996-08-12", "0991234567", " ANA@" + domain + " ", null);
            assertTrue(validator.validate(request).isEmpty());
            assertEquals("ana@" + domain, request.contactEmail());
        }
        assertHasInvalidField(new CreatePatientProfileRequest(
                "Ana Vera", "0100000017", "1996-08-12", "0991234567", "ana@institucion.edu.ec", null), "contactEmail");
    }

    @Test
    void trimsHumanReadableFieldsAndConvertsBlankOptionalAddressToNull() {
        var request = new CreatePatientProfileRequest(
                "  Ana María Vera  ", "0100000017", "1996-08-12", "0991234567", " ana@gmail.com ", "  ");

        assertEquals("Ana María Vera", request.fullName());
        assertEquals("ana@gmail.com", request.contactEmail());
        assertNull(request.address());
    }

    private static void assertHasInvalidField(CreatePatientProfileRequest request, String field) {
        assertTrue(validator.validate(request).stream().anyMatch(violation ->
                field.equals(violation.getPropertyPath().toString())
                        && "INVALID_FIELD".equals(violation.getMessage())));
    }
}
