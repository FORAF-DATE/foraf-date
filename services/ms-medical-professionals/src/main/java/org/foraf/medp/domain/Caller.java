package org.foraf.medp.domain;

import java.util.Objects;
import java.util.UUID;

/** The authenticated user performing an operation: the token subject and role. */
public record Caller(UUID userId, CallerRole role) {

    public Caller {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(role, "role");
    }

    /**
     * Decides the account a new specialist profile belongs to. An administrator registers any account and must
     * name it; an ophthalmologist registers only their own, which is taken from the token, so a client-supplied id
     * may be omitted but can never point to another account.
     */
    public UUID resolveProfileOwner(UUID requestedAuthUserId) {
        if (role == CallerRole.ADMIN) {
            if (requestedAuthUserId == null) {
                throw new InvalidSpecialistException("authUserId is required");
            }
            return requestedAuthUserId;
        }
        if (role == CallerRole.OPHTHALMOLOGIST
                && (requestedAuthUserId == null || requestedAuthUserId.equals(userId))) {
            return userId;
        }
        throw new ProfileAccessDeniedException("Not allowed to register a profile for another account");
    }

    /** Admins edit any profile; an ophthalmologist only their own. */
    public void requireProfileAccess(Specialist specialist) {
        boolean allowed = role == CallerRole.ADMIN
                || (role == CallerRole.OPHTHALMOLOGIST && specialist.authUserId().equals(userId));
        if (!allowed) {
            throw ProfileAccessDeniedException.forSpecialist(specialist.id());
        }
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
