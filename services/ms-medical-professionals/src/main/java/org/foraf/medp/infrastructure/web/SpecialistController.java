package org.foraf.medp.infrastructure.web;

import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.foraf.medp.application.usecase.ChangeSpecialistStatusCommand;
import org.foraf.medp.application.usecase.ListSpecialistsQuery;
import org.foraf.medp.application.usecase.RegisterSpecialistCommand;
import org.foraf.medp.application.usecase.SpecialistCommandHandler;
import org.foraf.medp.application.usecase.SpecialistQueryHandler;
import org.foraf.medp.application.usecase.SpecialtyQueryHandler;
import org.foraf.medp.application.usecase.SpecialtyServiceQueryHandler;
import org.foraf.medp.application.usecase.UpdateSpecialistCommand;
import org.foraf.medp.domain.OfferedService;
import org.foraf.medp.domain.ServiceCatalogUnavailableException;
import org.foraf.medp.domain.Specialist;
import org.foraf.medp.domain.Specialty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.foraf.medp.domain.SpecialistStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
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
 * command handler), status changes are ADMIN-only. Reads depend on the caller: an administrator sees everyone and an
 * ophthalmologist only their own profile (checked in the query handler).
 */
@RestController
@RequestMapping("/api/v1/medical-professionals/specialists")
public class SpecialistController {

    private static final Logger log = LoggerFactory.getLogger(SpecialistController.class);

    private final SpecialistCommandHandler commands;
    private final SpecialistQueryHandler queries;
    private final SpecialtyServiceQueryHandler offeredServices;
    private final SpecialtyQueryHandler specialties;

    public SpecialistController(SpecialistCommandHandler commands, SpecialistQueryHandler queries,
                                SpecialtyServiceQueryHandler offeredServices, SpecialtyQueryHandler specialties) {
        this.commands = commands;
        this.queries = queries;
        this.offeredServices = offeredServices;
        this.specialties = specialties;
    }

    @PostMapping
    public ResponseEntity<SpecialistResponse> create(@Valid @RequestBody CreateSpecialistRequest request,
                                                     Authentication authentication) {
        SpecialistResponse created = respond(commands.register(new RegisterSpecialistCommand(
                CallerResolver.from(authentication), request.authUserId(), request.fullName(), request.professionalLicenseNumber(),
                request.contactEmail(), request.specialtyIds(), request.serviceIds(), token(authentication))),
                authentication);
        return ResponseEntity.created(URI.create("/api/v1/medical-professionals/specialists/" + created.id()))
                .body(created);
    }

    @PutMapping("/{specialistId}")
    public SpecialistResponse update(@PathVariable UUID specialistId,
                                     @Valid @RequestBody UpdateSpecialistRequest request,
                                     Authentication authentication) {
        return respond(commands.update(new UpdateSpecialistCommand(
                CallerResolver.from(authentication), specialistId,
                request.fullName(), request.professionalLicenseNumber(), request.contactEmail(),
                request.specialtyIds(), request.serviceIds(), token(authentication))), authentication);
    }

    @PatchMapping("/{specialistId}/status")
    public SpecialistResponse changeStatus(@PathVariable UUID specialistId,
                                           @Valid @RequestBody ChangeSpecialistStatusRequest request,
                                           Authentication authentication) {
        return respond(commands.changeStatus(
                new ChangeSpecialistStatusCommand(specialistId, request.status())), authentication);
    }

    @GetMapping
    public List<SpecialistResponse> list(@RequestParam(required = false) UUID specialtyId,
                                         @RequestParam(required = false) SpecialistStatus status,
                                         Authentication authentication) {
        return respond(queries.list(CallerResolver.from(authentication),
                new ListSpecialistsQuery(specialtyId, status)), authentication);
    }

    /** The profile of the signed-in ophthalmologist, so a client never has to search the directory for it. */
    @GetMapping("/me")
    public SpecialistResponse own(Authentication authentication) {
        return respond(queries.own(CallerResolver.from(authentication)), authentication);
    }

    @GetMapping("/{specialistId}")
    public SpecialistResponse get(@PathVariable UUID specialistId, Authentication authentication) {
        return respond(queries.get(CallerResolver.from(authentication), specialistId), authentication);
    }

    private SpecialistResponse respond(Specialist specialist, Authentication authentication) {
        return respond(List.of(specialist), authentication).get(0);
    }

    /**
     * Names the specialties and the selected services with one catalog call each; the profiles are still returned,
     * with a null name, when the catalog cannot answer.
     */
    private List<SpecialistResponse> respond(List<Specialist> specialists, Authentication authentication) {
        String token = token(authentication);
        Set<UUID> specialtyIds = specialists.stream()
                .flatMap(specialist -> specialist.specialtyIds().stream())
                .collect(Collectors.toSet());
        Map<UUID, String> specialtyNames = Map.of();
        try {
            specialtyNames = specialties.find(specialtyIds, token).stream()
                    .collect(Collectors.toMap(Specialty::id, Specialty::name));
        } catch (ServiceCatalogUnavailableException exception) {
            log.warn("The names of the specialties could not be read", exception);
        }
        Set<UUID> idsWithServices = specialists.stream()
                .filter(specialist -> !specialist.serviceIds().isEmpty())
                .flatMap(specialist -> specialist.specialtyIds().stream())
                .collect(Collectors.toSet());
        Map<UUID, String> serviceNames = Map.of();
        try {
            serviceNames = offeredServices.find(idsWithServices, token).stream()
                    .collect(Collectors.toMap(OfferedService::id, OfferedService::name));
        } catch (ServiceCatalogUnavailableException exception) {
            log.warn("The names of the selected services could not be read", exception);
        }
        Map<UUID, String> finalServiceNames = serviceNames;
        Map<UUID, String> finalSpecialtyNames = specialtyNames;
        return specialists.stream()
                .map(specialist -> SpecialistResponse.from(specialist, finalServiceNames, finalSpecialtyNames))
                .toList();
    }

    private static String token(Authentication authentication) {
        return ((Jwt) authentication.getPrincipal()).getTokenValue();
    }
}
