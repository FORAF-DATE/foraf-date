package org.foraf.cord.adapter.messaging;

import java.time.Instant;
import java.util.UUID;

/** Identifiers only, never clinical text. */
record OrderEvent(UUID eventId, UUID orderId, UUID patientId, UUID specialistId, Instant occurredAt) {
}
