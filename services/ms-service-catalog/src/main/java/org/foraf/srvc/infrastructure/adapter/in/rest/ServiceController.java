package org.foraf.srvc.infrastructure.adapter.in.rest;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.foraf.srvc.domain.port.in.ChangeServiceStatusCommand;
import org.foraf.srvc.domain.port.in.ServiceCommandUseCase;
import org.foraf.srvc.domain.port.in.ServiceQueryUseCase;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Service catalog API. Role access is enforced per URL in {@code SecurityConfig}: reads are public and
 * mutations are ADMIN-only. Only ADMIN sees inactive services.
 */
@RestController
@RequestMapping("/api/v1/services")
public class ServiceController {

    private final ServiceCommandUseCase commands;
    private final ServiceQueryUseCase queries;

    public ServiceController(ServiceCommandUseCase commands, ServiceQueryUseCase queries) {
        this.commands = commands;
        this.queries = queries;
    }

    @PatchMapping("/{serviceId}/status")
    public ServiceResponse changeStatus(@PathVariable UUID serviceId,
                                        @Valid @RequestBody ChangeServiceStatusRequest request) {
        return ServiceResponse.from(commands.changeStatus(
                new ChangeServiceStatusCommand(serviceId, request.active())));
    }

    @GetMapping
    public List<ServiceResponse> list(Authentication authentication) {
        return queries.listServices(CallerContext.seesInactive(authentication)).stream()
                .map(ServiceResponse::from).toList();
    }

    @GetMapping("/{serviceId}")
    public ServiceResponse get(@PathVariable UUID serviceId, Authentication authentication) {
        return ServiceResponse.from(queries.getService(serviceId, CallerContext.seesInactive(authentication)));
    }
}
