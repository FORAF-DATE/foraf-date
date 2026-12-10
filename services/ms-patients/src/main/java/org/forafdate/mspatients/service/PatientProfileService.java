package org.forafdate.mspatients.service;

import jakarta.validation.Validator;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Set;
import java.util.UUID;
import org.forafdate.mspatients.error.ProfileRequestException;
import org.forafdate.mspatients.model.PatientProfile;
import org.forafdate.mspatients.repository.PatientProfileRepository;
import org.postgresql.util.PSQLException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import com.fasterxml.jackson.databind.JsonNode;

@Service
public class PatientProfileService {

    private static final Set<String> EDITABLE_FIELDS = Set.of("mobileNumber", "contactEmail", "address");
    private static final Set<String> READ_ONLY_FIELDS = Set.of(
            "fullName", "birthDate", "identificationNumber", "accountId", "authAccountId", "id", "patientId");
    private final PatientTokenVerifier tokens;
    private final PatientProfileRepository profiles;
    private final Validator validator;

    public PatientProfileService(PatientTokenVerifier tokens, PatientProfileRepository profiles,
            Validator validator) {
        this.tokens = tokens;
        this.profiles = profiles;
        this.validator = validator;
    }

    public PatientProfile currentProfile(String authorization) {
        return profiles.findByAuthAccountId(tokens.requirePatientAccount(authorization))
                .orElseThrow(PatientProfileService::profileNotFound);
    }

    public PatientProfile editProfile(String authorization, JsonNode changes) {
        UUID accountId = tokens.requirePatientAccount(authorization);
        if (!changes.isObject()) {
            throw new ProfileRequestException(HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST");
        }
        if (changes.isEmpty()) {
            throw new ProfileRequestException(HttpStatus.BAD_REQUEST, "EMPTY_PATCH");
        }
        for (var property : changes.properties()) {
            String field = property.getKey();
            if (READ_ONLY_FIELDS.contains(field)) {
                throw new ProfileRequestException(HttpStatus.FORBIDDEN, "READ_ONLY_FIELD", field);
            }
            if (!EDITABLE_FIELDS.contains(field)) {
                throw new ProfileRequestException(HttpStatus.BAD_REQUEST, "INVALID_FIELD", field);
            }
        }

        String mobileNumber = patchText(changes, "mobileNumber", false);
        String email = patchText(changes, "contactEmail", true);
        String address = patchText(changes, "address", true);
        try {
            return profiles.updateContactDetails(accountId,
                    mobileNumber == null ? null : normalizeMobileNumber(mobileNumber),
                    changes.has("contactEmail"), email, changes.has("address"), address)
                    .orElseThrow(PatientProfileService::profileNotFound);
        } catch (DataIntegrityViolationException exception) {
            throw profileConstraintError(exception);
        }
    }

    private String patchText(JsonNode changes, String field, boolean nullable) {
        JsonNode node = changes.get(field);
        if (node == null || (nullable && node.isNull())) {
            return null;
        }
        if (!node.isTextual()) {
            throw new ProfileRequestException(HttpStatus.BAD_REQUEST, "INVALID_FIELD", field);
        }
        String value = nullable ? CreatePatientProfileRequest.stripToNull(node.asText()) : node.asText();
        if ("contactEmail".equals(field)) {
            value = CreatePatientProfileRequest.normalizeEmail(value);
        }
        if (value != null && !validator.validateValue(CreatePatientProfileRequest.class, field, value).isEmpty()) {
            throw new ProfileRequestException(HttpStatus.BAD_REQUEST, "INVALID_FIELD", field);
        }
        return value;
    }

    private static String normalizeMobileNumber(String mobileNumber) {
        return mobileNumber.startsWith("+593") ? mobileNumber : "+593" + mobileNumber.substring(1);
    }

    private static ProfileRequestException profileNotFound() {
        return new ProfileRequestException(HttpStatus.NOT_FOUND, "PROFILE_NOT_FOUND");
    }

    public PatientProfile createProfile(String authorization, CreatePatientProfileRequest request) {
        UUID accountId = tokens.requirePatientAccount(authorization);
        LocalDate birthDate;
        try {
            birthDate = LocalDate.parse(request.birthDate());
        } catch (DateTimeParseException exception) {
            throw new ProfileRequestException(HttpStatus.BAD_REQUEST, "INVALID_FIELD", "birthDate");
        }
        PatientProfile profile = new PatientProfile(UUID.randomUUID(), request.fullName(),
                request.identificationNumber(), birthDate, normalizeMobileNumber(request.mobileNumber()),
                request.contactEmail(), request.address());
        try {
            return profiles.insertWithWelcomeEvent(accountId, profile);
        } catch (DataIntegrityViolationException exception) {
            throw profileConstraintError(exception);
        }
    }

    private static RuntimeException profileConstraintError(DataIntegrityViolationException exception) {
        if (exception.getMostSpecificCause() instanceof PSQLException postgres
                    && postgres.getServerErrorMessage() != null
                    && postgres.getServerErrorMessage().getConstraint() != null) {
            return switch (postgres.getServerErrorMessage().getConstraint()) {
                    case "uq_patient_profiles_auth_account" ->
                            new ProfileRequestException(HttpStatus.CONFLICT, "PROFILE_EXISTS");
                    case "uq_patient_profiles_identification" ->
                            new ProfileRequestException(HttpStatus.CONFLICT, "ID_ALREADY_USED",
                                    "identificationNumber");
                    case "ck_patient_profiles_cedula" ->
                            new ProfileRequestException(HttpStatus.BAD_REQUEST, "INVALID_FIELD",
                                    "identificationNumber");
                    case "ck_patient_profiles_birth_date" ->
                            new ProfileRequestException(HttpStatus.BAD_REQUEST, "INVALID_FIELD", "birthDate");
                    case "ck_patient_profiles_contact_email" ->
                            new ProfileRequestException(HttpStatus.BAD_REQUEST, "INVALID_FIELD", "contactEmail");
                    default -> exception;
            };
        }
        return exception;
    }
}
