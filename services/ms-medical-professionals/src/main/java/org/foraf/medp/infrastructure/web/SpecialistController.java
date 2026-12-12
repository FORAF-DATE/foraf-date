package org.foraf.medp.infrastructure.web;

import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.foraf.medp.application.usecase.ChangeSpecialistStatusCommand;
import org.foraf.medp.application.usecase.ListSpecialistsQuery;
import org.foraf.medp.application.usecase.RegisterSpecialistCommand;
import org.foraf.medp.application.usecase.SpecialistCommandHandler;
import org.foraf.medp.application.usecase.SpecialistQueryHandler;
import org.foraf.medp.application.usecase.UpdateSpecialistCommand;
import org.foraf.medp.domain.SpecialistStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Specialist directory API. Role access is enforced per URL in {@code SecurityConfig}: registering and editing a
 * profile is open to ADMIN and OPHTHALMOLOGIST (an ophthalmologist only for their own profile, checked in the
 * command handler), status changes are ADMIN-only. Reads depend on the caller: an administrator sees everyone, a
 * patient only ACTIVE specialists, and an ophthalmologist only their own profile (checked in the query handler).
 */
@RestController
@RequestMapping("/api/v1/medical-professionals/specialists")
public class SpecialistController {

    private final SpecialistCommandHandler commands;
    private final SpecialistQueryHandler queries;

    public SpecialistController(SpecialistCommandHandler commands, SpecialistQueryHandler queries) {
        this.commands = commands;
        this.queries = queries;
    }

    @PostMapping
    public ResponseEntity<SpecialistResponse> create(@Valid @RequestBody CreateSpecialistRequest request,
                                                     Authentication authentication) {
        SpecialistResponse created = SpecialistResponse.from(commands.register(new RegisterSpecialistCommand(
                CallerResolver.from(authentication), request.authUserId(), request.fullName(), request.professionalLicenseNumber(),
                request.contactEmail(), request.specialtyIds())));
        return ResponseEntity.created(URI.create("/api/v1/medical-professionals/specialists/" + created.id()))
                .body(created);
    }

    @PutMapping("/{specialistId}")
    public SpecialistResponse update(@PathVariable UUID specialistId,
                                     @Valid @RequestBody UpdateSpecialistRequest request,
                                     Authentication authentication) {
        return SpecialistResponse.from(commands.update(new UpdateSpecialistCommand(
                CallerResolver.from(authentication), specialistId,
                request.fullName(), request.professionalLicenseNumber(), request.contactEmail(),
                request.specialtyIds())));
    }

    @PatchMapping("/{specialistId}/status")
    public SpecialistResponse changeStatus(@PathVariable UUID specialistId,
                                           @Valid @RequestBody ChangeSpecialistStatusRequest request) {
        return SpecialistResponse.from(commands.changeStatus(
                new ChangeSpecialistStatusCommand(specialistId, request.status())));
    }

    @GetMapping
    public List<SpecialistResponse> list(@RequestParam(required = false) UUID specialtyId,
                                         @RequestParam(required = false) SpecialistStatus status,
                                         Authentication authentication) {
        return queries.list(CallerResolver.from(authentication), new ListSpecialistsQuery(specialtyId, status))
                .stream().map(SpecialistResponse::from).toList();
    }

    /** The profile of the signed-in ophthalmologist, so a client never has to search the directory for it. */
    @GetMapping("/me")
    public SpecialistResponse own(Authentication authentication) {
        return SpecialistResponse.from(queries.own(CallerResolver.from(authentication)));
    }

    @GetMapping("/{specialistId}")
    public SpecialistResponse get(@PathVariable UUID specialistId, Authentication authentication) {
        return SpecialistResponse.from(queries.get(CallerResolver.from(authentication), specialistId));
    }
}
