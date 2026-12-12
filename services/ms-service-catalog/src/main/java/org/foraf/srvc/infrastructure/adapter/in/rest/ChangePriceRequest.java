package org.foraf.srvc.infrastructure.adapter.in.rest;

import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

/** The new standard price; range and decimals are checked by the domain. */
public record ChangePriceRequest(@NotNull BigDecimal price) {
}
