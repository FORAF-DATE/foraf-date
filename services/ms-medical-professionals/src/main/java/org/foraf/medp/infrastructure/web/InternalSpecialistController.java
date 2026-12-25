package org.foraf.medp.infrastructure.web;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.foraf.medp.application.usecase.AvailableSlotsQuery;
import org.foraf.medp.application.usecase.AvailableSlotsQueryHandler;
import org.foraf.medp.application.usecase.SpecialistQueryHandler;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Endpoints for other services of the platform, authenticated with a shared secret instead of a user token. Without a
 * configured secret they refuse every call.
 */
@RestController
@RequestMapping("/internal/v1/medical-professionals/specialists")
public class InternalSpecialistController {

    private static final String SECRET_HEADER = "X-Internal-Secret";

    private final AvailableSlotsQueryHandler slots;
    private final SpecialistQueryHandler specialists;
    private final byte[] secret;

    public InternalSpecialistController(AvailableSlotsQueryHandler slots, SpecialistQueryHandler specialists,
                                        @Value("${medp.internal.shared-secret}") String secret) {
        this.slots = slots;
        this.specialists = specialists;
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
    }

    /** Active specialists of a specialty, with the specialties and services they attend; names are not resolved. */
    @GetMapping(params = "specialtyId")
    public List<SpecialistResponse> findBySpecialty(
            @RequestHeader(name = SECRET_HEADER, required = false) String presented,
            @RequestParam UUID specialtyId) {
        authenticate(presented);
        return specialists.findActiveBySpecialty(specialtyId).stream()
                .map(found -> SpecialistResponse.from(found, Map.of(), Map.of()))
                .toList();
    }

    @GetMapping(params = "ids")
    public List<InternalSpecialistResponse> find(
            @RequestHeader(name = SECRET_HEADER, required = false) String presented,
            @RequestParam Set<UUID> ids) {
        authenticate(presented);
        return specialists.findByIds(ids).stream()
                .map(found -> new InternalSpecialistResponse(found.id(), found.fullName(), found.isActive()))
                .toList();
    }

    @GetMapping("/{specialistId}/available-slots")
    public AvailableSlotsResponse availableSlots(
            @RequestHeader(name = SECRET_HEADER, required = false) String presented,
            @PathVariable UUID specialistId, @RequestParam UUID serviceId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        authenticate(presented);
        return new AvailableSlotsResponse(specialistId, serviceId, from, to,
                slots.find(new AvailableSlotsQuery(specialistId, serviceId, from, to)));
    }

    private void authenticate(String presented) {
        if (secret.length == 0 || presented == null
                || !MessageDigest.isEqual(secret, presented.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication is required");
        }
    }

    public record InternalSpecialistResponse(UUID id, String fullName, boolean active) {
    }
}
