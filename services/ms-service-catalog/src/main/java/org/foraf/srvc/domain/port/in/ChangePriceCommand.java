package org.foraf.srvc.domain.port.in;

import java.math.BigDecimal;

/** Sets the standard price; {@code actor} is the authenticated account that asked for it. */
public record ChangePriceCommand(BigDecimal price, String actor) {
}
