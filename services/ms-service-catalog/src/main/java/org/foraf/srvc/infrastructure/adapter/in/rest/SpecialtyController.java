package org.foraf.srvc.infrastructure.adapter.in.rest;

import java.util.List;
import org.foraf.srvc.domain.port.in.ServiceQueryUseCase;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Read-only specialty list; only ADMIN sees inactive specialties. */
@RestController
@RequestMapping("/api/v1/specialties")
public class SpecialtyController {

    private final ServiceQueryUseCase queries;

    public SpecialtyController(ServiceQueryUseCase queries) {
        this.queries = queries;
    }

    @GetMapping
    public List<SpecialtyResponse> list(Authentication authentication) {
        return queries.listSpecialties(CallerContext.seesInactive(authentication)).stream()
                .map(SpecialtyResponse::from).toList();
    }
}
