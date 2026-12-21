package org.forafdate.msauth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;
import java.time.Instant;
import org.forafdate.msauth.account.AccountStatus;
import org.forafdate.msauth.account.Role;
import org.forafdate.msauth.model.UserEntity;
import org.forafdate.msauth.repository.AuthSessionRepository;
import org.forafdate.msauth.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DirectorySessionRevokerUnitTest {

    private UserRepository users;
    private AuthSessionRepository sessions;
    private DirectorySessionRevoker revoker;

    @BeforeEach
    void setUp() {
        users = mock(UserRepository.class);
        sessions = mock(AuthSessionRepository.class);
        revoker = new DirectorySessionRevoker(users, sessions);
    }

    @Test
    void closesTheOpenSessionsOfAStaffAccountLookingItUpInLowerCase() {
        UserEntity receptionist = user("ana.receptionist", Role.RECEPTIONIST);
        when(users.findByUsername("ana.receptionist")).thenReturn(Optional.of(receptionist));
        when(sessions.revokeOpenSessions(any(), any())).thenReturn(2);

        assertEquals(2, revoker.revokeStaffSessions("Ana.Receptionist"));

        verify(sessions).revokeOpenSessions(any(), any());
    }

    @Test
    void withAnEventTimeItOnlyClosesTheSessionsOpenedBeforeIt() {
        UserEntity receptionist = user("ana.receptionist", Role.RECEPTIONIST);
        when(users.findByUsername("ana.receptionist")).thenReturn(Optional.of(receptionist));
        Instant eventTime = Instant.parse("2026-12-20T10:00:00Z");
        when(sessions.revokeOpenSessionsCreatedBefore(any(), any(), any())).thenReturn(1);

        assertEquals(1, revoker.revokeStaffSessions("ana.receptionist", eventTime));

        verify(sessions).revokeOpenSessionsCreatedBefore(eq(receptionist.getId()), any(), eq(
                eventTime.atOffset(java.time.ZoneOffset.UTC)));
        verify(sessions, never()).revokeOpenSessions(any(), any());
    }

    @Test
    void neverTouchesAPatientEvenWhenTheNameMatches() {
        when(users.findByUsername("someone")).thenReturn(Optional.of(user("someone", Role.PATIENT)));

        assertEquals(0, revoker.revokeStaffSessions("someone"));

        verify(sessions, never()).revokeOpenSessions(any(), any());
    }

    @Test
    void ignoresUnknownAndBlankNames() {
        when(users.findByUsername("ghost")).thenReturn(Optional.empty());

        assertEquals(0, revoker.revokeStaffSessions("ghost"));
        assertEquals(0, revoker.revokeStaffSessions(" "));
        assertEquals(0, revoker.revokeStaffSessions(null));

        verify(sessions, never()).revokeOpenSessions(any(), any());
    }

    private static UserEntity user(String username, Role role) {
        return new UserEntity(UUID.randomUUID(), username, null, role, AccountStatus.ACTIVE);
    }
}
