package org.forafdate.mspatients.controller;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.forafdate.mspatients.error.ProfileRequestException;
import org.forafdate.mspatients.model.PatientIdentity;
import org.forafdate.mspatients.repository.PatientProfileRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Patient reads for other services of the platform, which authorize their own user and authenticate here with a
 * shared secret. Without a configured secret every call is refused.
 */
@RestController
@RequestMapping("/internal/v1/patients")
public class InternalPatientController {

    private static final String SECRET_HEADER = "X-Internal-Secret";
    private static final int MIN_TERM_LENGTH = 3;
    private static final int MAX_RESULTS = 10;
    private static final int MAX_IDS = 100;

    private final PatientProfileRepository profiles;
    private final byte[] secret;

    public InternalPatientController(PatientProfileRepository profiles,
                                     @Value("${patients.internal.shared-secret}") String secret) {
        this.profiles = profiles;
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
    }

    @GetMapping("/search")
    public ResponseEntity<List<PatientIdentity>> search(
            @RequestHeader(name = SECRET_HEADER, required = false) String presented,
            @RequestParam String term) {
        authenticate(presented);
        String trimmed = term.strip();
        if (trimmed.length() < MIN_TERM_LENGTH) {
            throw new ProfileRequestException(HttpStatus.BAD_REQUEST, "INVALID_SEARCH");
        }
        return noStore(profiles.search(trimmed, MAX_RESULTS));
    }

    @GetMapping("/names")
    public ResponseEntity<List<PatientName>> names(
            @RequestHeader(name = SECRET_HEADER, required = false) String presented,
            @RequestParam Set<UUID> ids) {
        authenticate(presented);
        if (ids.isEmpty() || ids.size() > MAX_IDS) {
            throw new ProfileRequestException(HttpStatus.BAD_REQUEST, "INVALID_SEARCH");
        }
        return noStore(profiles.findByAuthAccountIds(ids).stream()
                .map(found -> new PatientName(found.patientId(), found.fullName()))
                .toList());
    }

    private void authenticate(String presented) {
        if (secret.length == 0 || presented == null
                || !MessageDigest.isEqual(secret, presented.getBytes(StandardCharsets.UTF_8))) {
            throw new ProfileRequestException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED");
        }
    }

    private static <T> ResponseEntity<T> noStore(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }

    public record PatientName(UUID patientId, String fullName) {
    }
}
