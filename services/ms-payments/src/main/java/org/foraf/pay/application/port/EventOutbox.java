package org.foraf.pay.application.port;

import java.util.List;
import java.util.UUID;

/** Events written together with the change that caused them, until they are published. */
public interface EventOutbox {

    record Pending(UUID eventId, String key, String payload) {
    }

    /** The events still to be published, oldest first. */
    List<Pending> pending();

    void published(UUID eventId);
}
