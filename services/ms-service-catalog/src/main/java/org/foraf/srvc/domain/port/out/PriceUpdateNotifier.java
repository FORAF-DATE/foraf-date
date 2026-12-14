package org.foraf.srvc.domain.port.out;

import org.foraf.srvc.domain.model.PriceUpdate;

/** Announces committed changes to the staff screens. Failures only lose the live update, never the change. */
public interface PriceUpdateNotifier {

    void notifyUpdate(PriceUpdate update);

    /** A service was created, edited, activated or deactivated. */
    void notifyServicesChanged();
}
