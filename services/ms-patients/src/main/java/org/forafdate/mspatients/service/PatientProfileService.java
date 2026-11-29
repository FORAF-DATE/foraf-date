package org.forafdate.mspatients.service;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.UUID;
import org.forafdate.mspatients.error.ProfileRequestException;
import org.forafdate.mspatients.repository.PatientProfileRepository;
import org.forafdate.mspatients.repository.PatientProfileRepository.PatientProfile;
import org.postgresql.util.PSQLException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class PatientProfileService {

    private final PatientSessionClient sessions;
    private final PatientProfileRepository profiles;

    public PatientProfileService(PatientSessionClient sessions, PatientProfileRepository profiles) {
        this.sessions = sessions;
        this.profiles = profiles;
    }

    public PatientProfile currentProfile(String authorization) {
        return profiles.findByAuthAccountId(sessions.requirePatientAccount(authorization))
                .orElseThrow(() -> new ProfileRequestException(HttpStatus.NOT_FOUND, "PROFILE_NOT_FOUND"));
    }

    public PatientProfile createProfile(String authorization, CreatePatientProfileRequest request) {
        UUID accountId = sessions.requirePatientAccount(authorization);
        LocalDate birthDate;
        try {
            birthDate = LocalDate.parse(request.birthDate());
        } catch (DateTimeParseException exception) {
            throw new ProfileRequestException(HttpStatus.BAD_REQUEST, "INVALID_FIELD", "birthDate");
        }
        PatientProfile profile = new PatientProfile(UUID.randomUUID(), request.fullName(),
                request.identificationNumber(), birthDate, "+593" + request.mobileNumber().substring(1),
                request.contactEmail(), request.address());
        try {
            return profiles.insertWithWelcomeEvent(accountId, profile);
        } catch (DataIntegrityViolationException exception) {
            if (exception.getMostSpecificCause() instanceof PSQLException postgres
                    && postgres.getServerErrorMessage() != null
                    && postgres.getServerErrorMessage().getConstraint() != null) {
                throw switch (postgres.getServerErrorMessage().getConstraint()) {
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
            throw exception;
        }
    }
}
