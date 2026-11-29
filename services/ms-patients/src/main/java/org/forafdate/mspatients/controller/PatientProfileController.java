package org.forafdate.mspatients.controller;

import org.forafdate.mspatients.repository.PatientProfileRepository.PatientProfile;
import org.forafdate.mspatients.service.PatientProfileService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PatientProfileController {

    private final PatientProfileService profiles;

    public PatientProfileController(PatientProfileService profiles) {
        this.profiles = profiles;
    }

    @GetMapping("/api/patients/me")
    public ResponseEntity<PatientProfile> currentProfile(
            @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(profiles.currentProfile(authorization));
    }
}
