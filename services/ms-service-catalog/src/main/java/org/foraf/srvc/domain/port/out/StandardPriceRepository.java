package org.foraf.srvc.domain.port.out;

import org.foraf.srvc.domain.model.StandardPrice;

/** Persists the single standard price and keeps the history of its changes. */
public interface StandardPriceRepository {

    StandardPrice current();

    /** Replaces the price and records the previous and the new value with the actor in the history. */
    void replace(StandardPrice price);
}
