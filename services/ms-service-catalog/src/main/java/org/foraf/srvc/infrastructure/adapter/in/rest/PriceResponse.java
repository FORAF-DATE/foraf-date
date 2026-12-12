package org.foraf.srvc.infrastructure.adapter.in.rest;

import java.math.BigDecimal;
import java.time.Instant;
import org.foraf.srvc.domain.model.StandardPrice;

/** The standard price with who changed it last and when. */
public record PriceResponse(BigDecimal price, String updatedBy, Instant updatedAt) {

    static PriceResponse from(StandardPrice price) {
        return new PriceResponse(price.amount(), price.updatedBy(), price.updatedAt());
    }
}
