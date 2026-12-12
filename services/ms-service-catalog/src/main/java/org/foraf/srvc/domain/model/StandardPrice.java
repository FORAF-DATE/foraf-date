package org.foraf.srvc.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import org.foraf.srvc.domain.exception.InvalidServiceException;

/** The single estimated price the foundation charges for every service, and who last changed it and when. */
public record StandardPrice(BigDecimal amount, String updatedBy, Instant updatedAt) {

    public static final BigDecimal MAX = new BigDecimal("99999999.99");

    public StandardPrice {
        if (amount == null) {
            throw new InvalidServiceException("Price is required");
        }
        if (amount.stripTrailingZeros().scale() > 2) {
            throw new InvalidServiceException("Price must have at most 2 decimal places");
        }
        amount = amount.setScale(2);
        if (amount.signum() < 0) {
            throw new InvalidServiceException("Price must not be negative");
        }
        if (amount.compareTo(MAX) > 0) {
            throw new InvalidServiceException("Price must not exceed " + MAX.toPlainString());
        }
        if (updatedBy == null || updatedBy.isBlank()) {
            throw new InvalidServiceException("Actor is required");
        }
        Objects.requireNonNull(updatedAt, "updatedAt");
    }
}
