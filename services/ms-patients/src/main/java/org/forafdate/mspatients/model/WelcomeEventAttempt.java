package org.forafdate.mspatients.model;

import java.util.UUID;

/** Data returned by the outbox when the dispatcher claims a welcome event. */
public record WelcomeEventAttempt(UUID eventId, int attemptCount, String body) {
}
