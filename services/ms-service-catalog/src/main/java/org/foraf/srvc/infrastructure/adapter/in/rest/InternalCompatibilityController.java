package org.foraf.srvc.infrastructure.adapter.in.rest;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.UUID;
import org.foraf.srvc.domain.port.in.SpecialistCompatibilityUseCase;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Specialists that can attend an active service, for other services of the platform. They authenticate with a shared
 * secret instead of a user token; without a configured secret every call is refused.
 */
@RestController
@RequestMapping("/internal/v1/services")
public class InternalCompatibilityController {

    private final SpecialistCompatibilityUseCase compatibility;
    private final byte[] secret;

    public InternalCompatibilityController(SpecialistCompatibilityUseCase compatibility,
                                           @Value("${srvc.internal.shared-secret}") String secret) {
        this.compatibility = compatibility;
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
    }

    @GetMapping("/{serviceId}/specialists")
    public List<CompatibleSpecialistResponse> specialistsOfService(
            @RequestHeader(name = "X-Internal-Secret", required = false) String presented,
            @PathVariable UUID serviceId) {
        if (secret.length == 0 || presented == null
                || !MessageDigest.isEqual(secret, presented.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication is required");
        }
        return compatibility.listSpecialistsForService(serviceId, false, null).stream()
                .map(CompatibleSpecialistResponse::from).toList();
    }
}
