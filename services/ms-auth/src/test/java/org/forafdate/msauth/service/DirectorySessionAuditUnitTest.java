package org.forafdate.msauth.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.forafdate.msauth.account.Role;
import org.forafdate.msauth.directory.DirectoryAuthenticationException;
import org.forafdate.msauth.directory.DirectoryAuthenticationException.Reason;
import org.forafdate.msauth.directory.DirectoryClient;
import org.forafdate.msauth.directory.StaffAccount;
import org.forafdate.msauth.directory.StaffRoleMapper;
import org.forafdate.msauth.repository.AuthSessionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DirectorySessionAuditUnitTest {

    private AuthSessionRepository sessions;
    private DirectoryClient directory;
    private DirectorySessionRevoker revoker;
    private DirectorySessionAudit audit;

    @BeforeEach
    void setUp() {
        sessions = mock(AuthSessionRepository.class);
        directory = mock(DirectoryClient.class);
        revoker = mock(DirectorySessionRevoker.class);
        audit = new DirectorySessionAudit(sessions, directory,
                new StaffRoleMapper("FORAF-Administrators", "FORAF-Receptionists", "FORAF-Specialists"),
                revoker, "svc.readonly");
        when(sessions.findUsernamesWithOpenSessionsExcluding(any(), eq(Role.PATIENT)))
                .thenReturn(List.of("enabled", "disabled", "gone", "no-role"));
        when(directory.findStaff("enabled")).thenReturn(Optional.of(account("enabled", true, "FORAF-Receptionists")));
        when(directory.findStaff("disabled")).thenReturn(Optional.of(account("disabled", false, "FORAF-Specialists")));
        when(directory.findStaff("gone")).thenReturn(Optional.empty());
        when(directory.findStaff("no-role")).thenReturn(Optional.of(account("no-role", true, "Printers")));
    }

    @Test
    void closesTheSessionsOfAccountsThatAreDisabledGoneOrOutOfEveryRoleGroup() {
        audit.run();

        verify(revoker).revokeStaffSessions("disabled");
        verify(revoker).revokeStaffSessions("gone");
        verify(revoker).revokeStaffSessions("no-role");
        verify(revoker, never()).revokeStaffSessions("enabled");
    }

    @Test
    void closesNothingWhenTheDirectoryCannotAnswer() {
        when(directory.findStaff("enabled")).thenThrow(new DirectoryAuthenticationException(Reason.UNAVAILABLE));

        audit.run();

        verify(revoker, never()).revokeStaffSessions(any());
    }

    @Test
    void doesNothingWithoutAServiceAccount() {
        new DirectorySessionAudit(sessions, directory,
                new StaffRoleMapper("FORAF-Administrators", "FORAF-Receptionists", "FORAF-Specialists"),
                revoker, "").run();

        verifyNoInteractions(sessions, directory, revoker);
    }

    private static StaffAccount account(String username, boolean enabled, String group) {
        return new StaffAccount(username, username, Set.of(group), enabled);
    }
}
