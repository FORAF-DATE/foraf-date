package org.forafdate.mspatients.service;

import java.util.UUID;
import org.forafdate.mspatients.config.JwtConfig;
import org.forafdate.mspatients.error.ProfileRequestException;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Component;

@Component
public class PatientTokenVerifier {

    private static final int BEARER_PREFIX_LENGTH = "Bearer ".length();
    private final JwtDecoder decoder;
    private final String keyId;
    private final PatientSessionStatus sessions;

    public PatientTokenVerifier(JwtDecoder decoder, JwtConfig jwtConfig, PatientSessionStatus sessions) {
        this.sessions = sessions;
        this.decoder = decoder;
        this.keyId = jwtConfig.keyId();
    }

    public UUID requirePatientAccount(String authorization) {
        if (authorization == null
                || !authorization.regionMatches(true, 0, "Bearer ", 0, BEARER_PREFIX_LENGTH)
                || authorization.substring(BEARER_PREFIX_LENGTH).isBlank()) {
            throw unauthenticated();
        }

        Jwt jwt;
        try {
            jwt = decoder.decode(authorization.substring(BEARER_PREFIX_LENGTH));
        } catch (JwtException exception) {
            throw unauthenticated();
        }

        if (!keyId.equals(jwt.getHeaders().get("kid"))) {
            throw unauthenticated();
        }

        String subject = jwt.getSubject();
        if (subject == null) {
            throw unauthenticated();
        }
        UUID accountId;
        try {
            accountId = UUID.fromString(subject);
        } catch (IllegalArgumentException exception) {
            throw unauthenticated();
        }

        if (!"PATIENT".equals(jwt.getClaimAsString("role"))) {
            throw new ProfileRequestException(HttpStatus.FORBIDDEN, "FORBIDDEN");
        }
        sessions.requireActive(authorization);
        return accountId;
    }

    private static ProfileRequestException unauthenticated() {
        return new ProfileRequestException(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED");
    }
}
