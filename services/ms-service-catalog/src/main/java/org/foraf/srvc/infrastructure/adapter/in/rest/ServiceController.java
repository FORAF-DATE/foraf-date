package org.foraf.srvc.infrastructure.adapter.in.rest;

import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.foraf.srvc.domain.port.in.ChangeServiceStatusCommand;
import org.foraf.srvc.domain.port.in.CreateServiceCommand;
import org.foraf.srvc.domain.port.in.ServiceCommandUseCase;
import org.foraf.srvc.domain.port.in.ServiceQueryUseCase;
import org.foraf.srvc.domain.port.in.UpdateServiceCommand;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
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

    @PostMapping
    public ResponseEntity<ServiceResponse> create(@Valid @RequestBody CreateServiceRequest request,
                                                  Authentication authentication) {
        ServiceResponse created = ServiceResponse.from(commands.create(new CreateServiceCommand(
                request.specialtyId(), request.compatibleSpecialtyIds(), request.code(), request.name(), request.description(),
                request.durationMinutes(), request.price(), Boolean.TRUE.equals(request.requiresPreparation()),
                CallerContext.actor(authentication))));
        return ResponseEntity.created(URI.create("/api/v1/services/" + created.id())).body(created);
    }

    @PutMapping("/{serviceId}")
    public ServiceResponse update(@PathVariable UUID serviceId, @Valid @RequestBody UpdateServiceRequest request,
                                  Authentication authentication) {
        return ServiceResponse.from(commands.update(new UpdateServiceCommand(serviceId, request.specialtyId(),
                request.compatibleSpecialtyIds(),
                request.code(), request.name(), request.description(), request.durationMinutes(), request.price(),
                Boolean.TRUE.equals(request.requiresPreparation()), CallerContext.actor(authentication))));
    }

    @PatchMapping("/{serviceId}/status")
    public ServiceResponse changeStatus(@PathVariable UUID serviceId,
                                        @Valid @RequestBody ChangeServiceStatusRequest request,
                                        Authentication authentication) {
        return ServiceResponse.from(commands.changeStatus(
                new ChangeServiceStatusCommand(serviceId, request.active(), CallerContext.actor(authentication))));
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
