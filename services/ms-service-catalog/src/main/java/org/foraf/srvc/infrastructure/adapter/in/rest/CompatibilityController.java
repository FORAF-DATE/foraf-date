package org.foraf.srvc.infrastructure.adapter.in.rest;

import java.util.List;
import java.util.UUID;
import org.foraf.srvc.domain.port.in.SpecialistCompatibilityUseCase;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Compatibility read of a service. Role access is enforced per URL in {@code SecurityConfig}
 * (ADMIN, PATIENT: an ophthalmologist only sees their own profile); the caller's token is relayed to
 * MS-Medical-Professionals.
 */
@RestController
@RequestMapping("/api/v1")
public class CompatibilityController {

    private final SpecialistCompatibilityUseCase compatibility;

    public CompatibilityController(SpecialistCompatibilityUseCase compatibility) {
        this.compatibility = compatibility;
    }

    @GetMapping("/services/{serviceId}/specialists")
    public List<CompatibleSpecialistResponse> specialistsOfService(@PathVariable UUID serviceId,
                                                                   Authentication authentication) {
        return compatibility.listSpecialistsForService(serviceId, CallerContext.seesInactive(authentication),
                CallerContext.bearerToken(authentication)).stream().map(CompatibleSpecialistResponse::from).toList();
    }
}
