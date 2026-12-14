package org.foraf.medp.infrastructure.web;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.foraf.medp.application.usecase.SpecialtyServiceQueryHandler;
import org.foraf.medp.domain.OfferedService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** The services covered by the specialties selected in a specialist profile; ADMIN and OPHTHALMOLOGIST only. */
@RestController
public class SpecialtyServiceController {

    private static final int MAX_SPECIALTIES = 20;

    private final SpecialtyServiceQueryHandler queries;

    public SpecialtyServiceController(SpecialtyServiceQueryHandler queries) {
        this.queries = queries;
    }

    @GetMapping("/api/v1/medical-professionals/specialty-services")
    public List<OfferedService> find(@RequestParam Set<UUID> specialtyIds, @AuthenticationPrincipal Jwt jwt) {
        if (specialtyIds.size() > MAX_SPECIALTIES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Too many specialties");
        }
        return queries.find(specialtyIds, jwt.getTokenValue());
    }
}
