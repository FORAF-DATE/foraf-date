package org.forafdate.mspatients.controller;

import jakarta.validation.Valid;
import java.net.URI;
import java.time.LocalDate;
import org.forafdate.mspatients.repository.PatientProfileRepository.PatientProfile;
import org.forafdate.mspatients.service.CreatePatientProfileRequest;
import org.forafdate.mspatients.service.PatientProfileService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PatientProfileController {

    private final PatientProfileService profiles;

    public PatientProfileController(PatientProfileService profiles) {
        this.profiles = profiles;
    }

    @PostMapping("/api/patients")
    public ResponseEntity<ProfileCreated> createProfile(
            @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @Valid @RequestBody CreatePatientProfileRequest request) {
        PatientProfile profile = profiles.createProfile(authorization, request);
        return ResponseEntity.created(URI.create("/api/patients/me"))
                .cacheControl(CacheControl.noStore())
                .body(new ProfileCreated(profile.fullName(), "PENDING"));
    }

    @GetMapping("/api/patients/me")
    public ResponseEntity<ProfileView> currentProfile(
            @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        PatientProfile profile = profiles.currentProfile(authorization);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new ProfileView(profile.fullName(), profile.identificationNumber(), profile.birthDate(),
                        "0" + profile.whatsappNumber().substring(4), profile.contactEmail(), profile.address()));
    }

    public record ProfileCreated(String fullName, String welcomeStatus) {
    }

    public record ProfileView(String fullName, String identificationNumber, LocalDate birthDate,
            String mobileNumber, String contactEmail, String address) {
    }
}
