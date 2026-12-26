package org.foraf.appt.application.port;

import java.time.Instant;

/** A slot was held until `expiresAt`; published once the hold is committed. */
public record SlotHeld(Instant expiresAt) {
}
