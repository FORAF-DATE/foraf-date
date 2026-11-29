package org.forafdate.msauth.sessions;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;
import org.forafdate.msauth.users.Role;
import org.forafdate.msauth.users.UserEntity;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class InternalPatientSessionController {

    private final SessionService sessionService;
    private final byte[] serviceKey;

    public InternalPatientSessionController(SessionService sessionService,
            @Value("${auth.internal.patients-service-key}") String serviceKey) {
        this.sessionService = sessionService;
        this.serviceKey = serviceKey.getBytes(StandardCharsets.UTF_8);
    }

    @GetMapping("/internal/auth/patient-session")
    public ResponseEntity<PatientIdentity> validate(
            @RequestHeader(name = "X-Patients-Service-Key", defaultValue = "") String presentedKey,
            @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        if (serviceKey.length == 0 || !MessageDigest.isEqual(serviceKey, presentedKey.getBytes(StandardCharsets.UTF_8))) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }

        UserEntity patient = sessionService.requireActivePatient(authorization);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new PatientIdentity(patient.getId(), patient.getRole()));
    }

    public record PatientIdentity(UUID accountId, Role role) {
    }
}
