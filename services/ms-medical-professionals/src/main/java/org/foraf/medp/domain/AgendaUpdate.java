package org.foraf.medp.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * Tells the connected clients that the agenda of a specialist changed. It deliberately carries no schedule or block
 * details: clients re-read what they show through the REST endpoints.
 */
public record AgendaUpdate(AgendaUpdateType type, UUID specialistId, Instant occurredAt) {
}
