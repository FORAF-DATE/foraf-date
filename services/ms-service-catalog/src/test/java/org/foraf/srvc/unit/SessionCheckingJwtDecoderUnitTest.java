package org.foraf.srvc.unit;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import org.foraf.srvc.infrastructure.security.AuthSessionStatus;
import org.foraf.srvc.infrastructure.security.SessionCheckingJwtDecoder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

class SessionCheckingJwtDecoderUnitTest {

    private JwtDecoder delegate;
    private AuthSessionStatus sessions;
    private SessionCheckingJwtDecoder decoder;

    @BeforeEach
    void setUp() {
        delegate = mock(JwtDecoder.class);
        sessions = mock(AuthSessionStatus.class);
        decoder = new SessionCheckingJwtDecoder(delegate, sessions);
    }

    private static Jwt jwt(String role, String id) {
        Jwt.Builder builder = Jwt.withTokenValue("token").header("alg", "RS256").claim("role", role)
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60));
        if (id != null) {
            builder.jti(id);
        }
        return builder.build();
    }

    @Test
    void aTokenWhoseSessionIsActiveIsAccepted() {
        Jwt jwt = jwt("ADMINISTRATOR", "session-1");
        when(delegate.decode("token")).thenReturn(jwt);

        assertSame(jwt, decoder.decode("token"));

        verify(sessions).requireActive("session-1", "token");
    }

    @Test
    void aSignedOutSessionIsRejected() {
        when(delegate.decode("token")).thenReturn(jwt("PATIENT", "session-2"));
        org.mockito.Mockito.doThrow(new BadJwtException("signed out")).when(sessions).requireActive("session-2", "token");

        assertThrows(BadJwtException.class, () -> decoder.decode("token"));
    }

    @Test
    void aTokenWithoutASessionIsRejectedBeforeCallingMsAuth() {
        when(delegate.decode("token")).thenReturn(jwt("ADMINISTRATOR", null));

        assertThrows(BadJwtException.class, () -> decoder.decode("token"));

        verify(sessions, never()).requireActive(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void anInternalServiceTokenBelongsToNoSessionAndIsNotChecked() {
        Jwt jwt = jwt("INTERNAL_SERVICE", null);
        when(delegate.decode("token")).thenReturn(jwt);

        assertSame(jwt, decoder.decode("token"));

        verify(sessions, never()).requireActive(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }
}
