package org.forafdate.mspatients.service;

import org.forafdate.mspatients.error.ProfileRequestException;
import org.forafdate.mspatients.repository.PatientProfileRepository;
import org.forafdate.mspatients.repository.PatientProfileRepository.PatientProfile;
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
}
