package org.foraf.srvc.infrastructure.security;

import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

/**
 * Accepts a token only when its signature and claims are valid and MS-Auth still holds its session as active. Tokens of
 * the internal service role belong to no user session, so they are not checked.
 */
public class SessionCheckingJwtDecoder implements JwtDecoder {

    private static final String INTERNAL_SERVICE_ROLE = "INTERNAL_SERVICE";

    private final JwtDecoder delegate;
    private final AuthSessionStatus sessions;

    public SessionCheckingJwtDecoder(JwtDecoder delegate, AuthSessionStatus sessions) {
        this.delegate = delegate;
        this.sessions = sessions;
    }

    @Override
    public Jwt decode(String token) throws JwtException {
        Jwt jwt = delegate.decode(token);
        if (INTERNAL_SERVICE_ROLE.equals(jwt.getClaimAsString("role"))) {
            return jwt;
        }
        String sessionId = jwt.getId();
        if (sessionId == null || sessionId.isBlank()) {
            throw new BadJwtException("The token carries no session");
        }
        sessions.requireActive(sessionId, token);
        return jwt;
    }
}
