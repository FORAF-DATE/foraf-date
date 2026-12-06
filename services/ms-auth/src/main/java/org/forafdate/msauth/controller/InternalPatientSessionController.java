package org.forafdate.msauth.controller;

import org.forafdate.msauth.service.SessionService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class InternalPatientSessionController {
    private final SessionService sessions;

    public InternalPatientSessionController(SessionService sessions) {
        this.sessions = sessions;
    }

    @GetMapping("/internal/auth/patient-session")
    public ResponseEntity<Void> validate(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        sessions.requireActivePatient(authorization);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }
}
