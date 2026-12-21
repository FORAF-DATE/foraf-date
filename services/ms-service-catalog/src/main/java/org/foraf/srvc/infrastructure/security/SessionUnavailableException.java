package org.foraf.srvc.infrastructure.security;

import org.springframework.security.oauth2.jwt.BadJwtException;

/** MS-Auth could not confirm the session; the request is refused with 503 rather than treated as signed out. */
public class SessionUnavailableException extends BadJwtException {

    public SessionUnavailableException(String message) {
        super(message);
    }
}
