package org.foraf.srvc.domain.model;

/** The standard price changed; handled after the transaction commits, like a service change. */
public record PriceChangedEvent(StandardPrice price) {
}
