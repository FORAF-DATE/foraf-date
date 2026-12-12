package org.foraf.medp.infrastructure.web;

import java.util.UUID;
import org.foraf.medp.domain.Caller;
import org.foraf.medp.domain.CallerRole;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;

/** Builds the domain {@link Caller} from the authenticated JWT: subject as user id, {@code ROLE_*} as role. */
final class CallerResolver {

    private CallerResolver() {
    }

    static Caller from(Authentication authentication) {
        if (!(authentication.getPrincipal() instanceof Jwt jwt)) {
            throw new AccessDeniedException("A JWT is required");
        }
        UUID userId;
        try {
            userId = UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw new AccessDeniedException("The token subject is not a valid user id");
        }
        for (CallerRole role : CallerRole.values()) {
            boolean granted = authentication.getAuthorities().stream()
                    .anyMatch(authority -> authority.getAuthority().equals("ROLE_" + role.name()));
            if (granted) {
                return new Caller(userId, role);
            }
        }
        throw new AccessDeniedException("The token has no recognized role");
    }
}
