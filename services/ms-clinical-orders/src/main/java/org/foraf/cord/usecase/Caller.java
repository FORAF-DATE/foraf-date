package org.foraf.cord.usecase;

import java.util.UUID;

/** Who is asking. The token is needed to learn the specialist profile of an ophthalmologist. */
public record Caller(UUID accountId, boolean patient, String token) {
}
