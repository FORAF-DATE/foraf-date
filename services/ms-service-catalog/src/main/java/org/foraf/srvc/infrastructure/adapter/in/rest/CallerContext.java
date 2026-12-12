package org.foraf.srvc.infrastructure.adapter.in.rest;

import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;

/** Reads who is calling from the authentication; anonymous (PUBLIC) callers have none. */
final class CallerContext {

    private CallerContext() {
    }

    /** Only {@code ADMIN} may see inactive services; everyone else, including PUBLIC callers, sees active ones. */
    static boolean seesInactive(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("ROLE_ADMIN"));
    }

    /** The audit actor: the token subject (the MS-Auth user id). Mutations are ADMIN-only, so it is always set. */
    static String actor(Authentication authentication) {
        return authentication.getName();
    }

    /** The caller's own token, relayed to MS-Medical-Professionals; compatibility reads always have a session. */
    static String bearerToken(Authentication authentication) {
        return ((Jwt) authentication.getPrincipal()).getTokenValue();
    }
}
