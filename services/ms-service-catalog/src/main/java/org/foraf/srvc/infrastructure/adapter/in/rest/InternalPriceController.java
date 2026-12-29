package org.foraf.srvc.infrastructure.adapter.in.rest;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.foraf.srvc.application.command.PriceHandler;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** The standard price for other services, which present the shared secret instead of a user token. */
@RestController
public class InternalPriceController {

    public record InternalPrice(BigDecimal amount) {
    }

    private final PriceHandler prices;
    private final byte[] secret;

    public InternalPriceController(PriceHandler prices, @Value("${srvc.internal.shared-secret}") String secret) {
        this.prices = prices;
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
    }

    @GetMapping("/internal/v1/price")
    public InternalPrice price(@RequestHeader(name = "X-Internal-Secret", required = false) String presented) {
        if (secret.length == 0 || presented == null
                || !MessageDigest.isEqual(secret, presented.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication is required");
        }
        return new InternalPrice(prices.current().amount());
    }
}
