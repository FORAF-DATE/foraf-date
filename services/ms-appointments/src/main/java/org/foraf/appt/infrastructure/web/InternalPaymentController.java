package org.foraf.appt.infrastructure.web;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;
import org.foraf.appt.application.query.PayabilityQueryHandler;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** For MS-Payments, which proves itself with a shared secret instead of a user token. */
@RestController
@RequestMapping("/internal/v1/appointments")
public class InternalPaymentController {

    private final PayabilityQueryHandler payability;
    private final byte[] secret;

    public InternalPaymentController(PayabilityQueryHandler payability,
                                     @Value("${appt.internal.shared-secret}") String secret) {
        this.payability = payability;
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
    }

    @GetMapping("/{id}/payability")
    public PayabilityQueryHandler.Payability payability(
            @RequestHeader(name = "X-Internal-Secret", required = false) String presented, @PathVariable UUID id) {
        // An empty secret turns the endpoint off.
        if (secret.length == 0 || presented == null
                || !MessageDigest.isEqual(secret, presented.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        return payability.of(id);
    }
}
