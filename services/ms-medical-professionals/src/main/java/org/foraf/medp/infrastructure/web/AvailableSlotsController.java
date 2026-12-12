package org.foraf.medp.infrastructure.web;

import java.time.LocalDate;
import java.util.UUID;
import org.foraf.medp.application.usecase.AvailableSlotsQuery;
import org.foraf.medp.application.usecase.AvailableSlotsQueryHandler;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Available slots of a specialist. Role access is enforced per URL in {@code SecurityConfig}. */
@RestController
@RequestMapping("/api/v1/medical-professionals/specialists/{specialistId}/available-slots")
public class AvailableSlotsController {

    private final AvailableSlotsQueryHandler queries;

    public AvailableSlotsController(AvailableSlotsQueryHandler queries) {
        this.queries = queries;
    }

    @GetMapping
    public AvailableSlotsResponse get(@PathVariable UUID specialistId, @RequestParam UUID serviceId,
                                      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return new AvailableSlotsResponse(specialistId, serviceId, from, to,
                queries.find(new AvailableSlotsQuery(specialistId, serviceId, from, to)));
    }
}
