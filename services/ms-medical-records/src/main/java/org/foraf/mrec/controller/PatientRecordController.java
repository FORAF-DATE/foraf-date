package org.foraf.mrec.controller;

import java.util.List;
import java.util.UUID;
import org.foraf.mrec.service.PatientRecordService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The patient is always the signed-in account: no request names another one. */
@RestController
@RequestMapping("/api/v1/records/me")
@PreAuthorize("hasRole('PATIENT')")
public class PatientRecordController {

    private final PatientRecordService service;

    public PatientRecordController(PatientRecordService service) {
        this.service = service;
    }

    @GetMapping
    public List<PatientRecordService.PatientRecord> mine(@AuthenticationPrincipal Jwt jwt) {
        return service.mine(UUID.fromString(jwt.getSubject()));
    }

    @GetMapping("/{id}")
    public PatientRecordService.PatientRecord one(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return service.mine(UUID.fromString(jwt.getSubject()), id);
    }
}
