package org.foraf.medp.domain;

import java.util.Objects;
import java.util.UUID;

/** The authenticated user performing an operation: the token subject and role. */
public record Caller(UUID userId, CallerRole role) {

    public Caller {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(role, "role");
    }

    /** Admins manage any agenda; an ophthalmologist only their own. */
    public void requireAgendaAccess(Specialist specialist) {
        boolean allowed = role == CallerRole.ADMIN
                || (role == CallerRole.OPHTHALMOLOGIST && specialist.authUserId().equals(userId));
        if (!allowed) {
            throw new AgendaAccessDeniedException(specialist.id());
        }
    }
}
