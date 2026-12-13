package org.foraf.srvc.domain.port.out;

import org.foraf.srvc.domain.model.PriceUpdate;

/** Announces a committed price change. Failures only lose the live update, never the change. */
public interface PriceUpdateNotifier {

    void notifyUpdate(PriceUpdate update);
}
