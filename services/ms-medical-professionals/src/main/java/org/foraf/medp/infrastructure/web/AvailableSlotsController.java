package org.foraf.medp.infrastructure.web;

import java.time.LocalDate;
import java.util.UUID;
import org.foraf.medp.application.usecase.AvailableSlotsQuery;
import org.foraf.medp.application.usecase.AvailableSlotsQueryHandler;
import org.foraf.medp.application.usecase.SpecialistQueryHandler;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Available slots of a specialist. Role access is enforced per URL in {@code SecurityConfig}; an ophthalmologist may
 * only ask for their own slots, which the specialist query handler checks.
 */
@RestController
@RequestMapping("/api/v1/medical-professionals/specialists/{specialistId}/available-slots")
public class AvailableSlotsController {

    private final AvailableSlotsQueryHandler queries;
    private final SpecialistQueryHandler specialists;

    public AvailableSlotsController(AvailableSlotsQueryHandler queries, SpecialistQueryHandler specialists) {
        this.queries = queries;
        this.specialists = specialists;
    }

    @GetMapping
    public AvailableSlotsResponse get(Authentication authentication, @PathVariable UUID specialistId,
                                      @RequestParam UUID serviceId,
                                      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        specialists.get(CallerResolver.from(authentication), specialistId);
        return new AvailableSlotsResponse(specialistId, serviceId, from, to,
                queries.find(new AvailableSlotsQuery(specialistId, serviceId, from, to)));
    }
}
