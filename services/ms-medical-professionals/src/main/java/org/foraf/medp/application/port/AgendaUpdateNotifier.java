package org.foraf.medp.application.port;

import org.foraf.medp.domain.AgendaUpdate;

/** Announces agenda changes to every service instance so each can push them to its connected clients. */
public interface AgendaUpdateNotifier {

    /** Best effort: a failure to announce must never fail the change that was already persisted. */
    void notifyUpdate(AgendaUpdate update);
}
