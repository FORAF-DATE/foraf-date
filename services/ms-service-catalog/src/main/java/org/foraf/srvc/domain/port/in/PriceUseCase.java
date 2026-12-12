package org.foraf.srvc.domain.port.in;

import org.foraf.srvc.domain.model.StandardPrice;

/** Reads and changes the single standard price of every service. */
public interface PriceUseCase {

    StandardPrice current();

    /** Repeating the current price is a no-op: nothing is written, audited, or evicted. */
    StandardPrice change(ChangePriceCommand command);
}
