package org.forafdate.mspatients.service;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Locale;
import org.forafdate.mspatients.error.ProfileRequestException;
import org.springframework.http.HttpStatus;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;

public record CreatePatientProfileRequest(
        @NotBlank(message = "REQUIRED")
        @Pattern(regexp = "[\\p{L}\\p{M} '’\\p{Pd}]+", message = "INVALID_FIELD") String fullName,
        @NotBlank(message = "REQUIRED")
        @JsonDeserialize(using = StrictString.class) String identificationNumber,
        @NotBlank(message = "REQUIRED")
        @Pattern(regexp = "[0-9]{4}-[0-9]{2}-[0-9]{2}", message = "INVALID_FIELD") String birthDate,
        @NotBlank(message = "REQUIRED")
        @Pattern(regexp = "(?:0|[+]593)9[0-9]{8}", message = "INVALID_FIELD")
        @JsonDeserialize(using = StrictString.class) String mobileNumber,
        @NotBlank(message = "REQUIRED")
        @Email(message = "INVALID_FIELD")
        @Pattern(regexp = "[^\\s@]+@(?:gmail|hotmail|outlook)\\.com", message = "INVALID_FIELD")
        @Size(max = 254, message = "INVALID_FIELD")
        @JsonDeserialize(using = StrictString.class) String contactEmail,
        String address) {

    public CreatePatientProfileRequest {
        fullName = stripToNull(fullName);
        identificationNumber = blankToNull(identificationNumber);
        birthDate = blankToNull(birthDate);
        mobileNumber = blankToNull(mobileNumber);
        contactEmail = normalizeEmail(contactEmail);
        address = stripToNull(address);
    }

    @JsonAnySetter
    public void rejectUnknownField(String field, JsonNode value) {
        switch (field) {
            case "id", "patientId", "accountId", "authAccountId" ->
                    throw new ProfileRequestException(HttpStatus.FORBIDDEN, "FORBIDDEN");
            default -> throw new ProfileRequestException(HttpStatus.BAD_REQUEST, "INVALID_FIELD", field);
        }
    }

    static String stripToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    static String normalizeEmail(String value) {
        String email = stripToNull(value);
        return email == null ? null : email.toLowerCase(Locale.ROOT);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    public static class StrictString extends ValueDeserializer<String> {
        @Override
        public String deserialize(JsonParser parser, DeserializationContext context) {
            if (parser.currentToken() != JsonToken.VALUE_STRING) {
                return context.reportInputMismatch(String.class, "Expected a JSON string");
            }
            return parser.getString();
        }
    }
}
