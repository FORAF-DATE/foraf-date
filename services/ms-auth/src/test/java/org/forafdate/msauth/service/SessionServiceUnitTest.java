package org.forafdate.msauth.service;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.forafdate.msauth.account.AccountStatus;
import org.forafdate.msauth.account.Role;
import org.forafdate.msauth.error.ApiException;
import org.forafdate.msauth.error.ErrorCode;
import org.forafdate.msauth.model.AuthSessionEntity;
import org.forafdate.msauth.model.UserEntity;
import org.forafdate.msauth.repository.AuthSessionRepository;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SessionServiceUnitTest {

    private static final String TOKEN = "token";
    private static final String HEADER = "Bearer " + TOKEN;

    private final AuthSessionRepository sessions = mock(AuthSessionRepository.class);
    private final SessionTokenGenerator hashes = new SessionTokenGenerator();
    private final JwtTokenService tokens = mock(JwtTokenService.class);
    private final SessionService service = new SessionService(sessions, hashes, tokens, 30);
    private final UUID sessionId = UUID.randomUUID();

    @Test
    void returnsTheAccountOfAnActiveSession() {
        UserEntity patient = user(Role.PATIENT, AccountStatus.ACTIVE);
        store(patient, hashes.hash(TOKEN), inOneHour(), null);

        assertSame(patient, service.requireActivePatient(HEADER));
    }

    @Test
    void requiresABearerToken() {
        for (String header : new String[] {null, "Basic abc", "Bearer   "}) {
            assertRejected(ErrorCode.SESSION_REQUIRED, header);
        }
    }

    @Test
    void rejectsUnknownRevokedReplacedAndExpiredSessions() {
        UserEntity patient = user(Role.PATIENT, AccountStatus.ACTIVE);
        claims(sessionId.toString());
        when(sessions.findWithUserById(sessionId)).thenReturn(Optional.empty());
        assertRejected(ErrorCode.SESSION_INVALID, HEADER);

        store(patient, hashes.hash("another token"), inOneHour(), null);
        assertRejected(ErrorCode.SESSION_INVALID, HEADER);

        store(patient, hashes.hash(TOKEN), inOneHour(), OffsetDateTime.now());
        assertRejected(ErrorCode.SESSION_INVALID, HEADER);

        store(patient, hashes.hash(TOKEN), OffsetDateTime.now().minusMinutes(1), null);
        assertRejected(ErrorCode.SESSION_EXPIRED, HEADER);

        claims("not-a-uuid");
        assertRejected(ErrorCode.SESSION_INVALID, HEADER);
    }

    @Test
    void rejectsADisabledAccountAndAStaffAccountWhereAPatientIsNeeded() {
        store(user(Role.PATIENT, AccountStatus.DISABLED), hashes.hash(TOKEN), inOneHour(), null);
        assertRejected(ErrorCode.SESSION_INVALID, HEADER);

        store(user(Role.ADMINISTRATOR, AccountStatus.ACTIVE), hashes.hash(TOKEN), inOneHour(), null);
        assertRejected(ErrorCode.SESSION_INVALID, HEADER);
    }

    private void assertRejected(ErrorCode code, String header) {
        ApiException failure = assertThrows(ApiException.class, () -> service.requireActivePatient(header));

        assertEquals(code, failure.code(), String.valueOf(header));
    }

    private void claims(String jti) {
        when(tokens.decode(TOKEN)).thenReturn(new JwtTokenService.JwtClaims(jti, "subject", "name", "PATIENT"));
    }

    private void store(UserEntity user, String hash, OffsetDateTime expiresAt, OffsetDateTime revokedAt) {
        claims(sessionId.toString());
        when(sessions.findWithUserById(sessionId)).thenReturn(Optional.of(new AuthSessionEntity(
                sessionId, user, hash, OffsetDateTime.now().minusHours(1), expiresAt, revokedAt)));
    }

    private static UserEntity user(Role role, AccountStatus status) {
        return new UserEntity(UUID.randomUUID(), "user", "hash", role, status);
    }

    private static OffsetDateTime inOneHour() {
        return OffsetDateTime.now().plusHours(1);
    }
}
