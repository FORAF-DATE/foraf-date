package org.forafdate.msauth.service;

import static org.mockito.ArgumentMatchers.any;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ScheduledFuture;
import org.forafdate.msauth.account.Role;
import org.forafdate.msauth.directory.DirectoryAuthenticationException;
import org.forafdate.msauth.directory.DirectoryAuthenticationException.Reason;
import org.forafdate.msauth.directory.DirectoryClient;
import org.forafdate.msauth.directory.StaffAccount;
import org.forafdate.msauth.directory.StaffRoleMapper;
import org.forafdate.msauth.repository.AuthSessionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.scheduling.TaskScheduler;

class DirectorySessionAuditUnitTest {

    private AuthSessionRepository sessions;
    private DirectoryClient directory;
    private DirectorySessionRevoker revoker;
    private DirectorySessionAudit audit;
    private TaskScheduler scheduler;
    private ScheduledFuture<?> retry;

    @BeforeEach
    void setUp() {
        sessions = mock(AuthSessionRepository.class);
        directory = mock(DirectoryClient.class);
        revoker = mock(DirectorySessionRevoker.class);
        scheduler = mock(TaskScheduler.class);
        retry = mock(ScheduledFuture.class);
        doReturn(retry).when(scheduler).schedule(any(Runnable.class), any(Instant.class));
        audit = new DirectorySessionAudit(sessions, directory,
                new StaffRoleMapper("FORAF-Administrators", "FORAF-Receptionists", "FORAF-Specialists"),
                revoker, "svc.readonly", scheduler, Duration.ofMinutes(5));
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
                revoker, "", scheduler, Duration.ofMinutes(5)).run();

        verifyNoInteractions(sessions, directory, revoker, scheduler);
    }

    @Test
    void triesAgainSoonWhenTheDirectoryCannotAnswerAndRunsTheAuditAgain() {
        when(directory.findStaff("enabled")).thenThrow(new DirectoryAuthenticationException(Reason.UNAVAILABLE));

        audit.run();

        ArgumentCaptor<Runnable> next = ArgumentCaptor.forClass(Runnable.class);
        ArgumentCaptor<Instant> when = ArgumentCaptor.forClass(Instant.class);
        verify(scheduler).schedule(next.capture(), when.capture());
        assertTrue(when.getValue().isAfter(Instant.now().plusSeconds(240)));
        assertTrue(when.getValue().isBefore(Instant.now().plusSeconds(360)));

        doReturn(Optional.of(account("enabled", true, "FORAF-Receptionists"))).when(directory).findStaff("enabled");
        next.getValue().run();

        verify(revoker).revokeStaffSessions("disabled");
        verify(scheduler, times(1)).schedule(any(Runnable.class), any(Instant.class));
    }

    @Test
    void keepsOnlyOneRetryWaitingWhenTheDirectoryStaysDown() {
        when(directory.findStaff("enabled")).thenThrow(new DirectoryAuthenticationException(Reason.INVALID_CREDENTIALS));

        audit.run();
        audit.run();

        verify(scheduler, times(1)).schedule(any(Runnable.class), any(Instant.class));
    }

    @Test
    void asksAgainAfterTheRetryRunsAndTheDirectoryIsStillDown() {
        when(directory.findStaff("enabled")).thenThrow(new DirectoryAuthenticationException(Reason.UNAVAILABLE));
        audit.run();
        ArgumentCaptor<Runnable> next = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler).schedule(next.capture(), any(Instant.class));

        next.getValue().run();

        verify(scheduler, times(2)).schedule(any(Runnable.class), any(Instant.class));
    }

    @Test
    void cancelsAWaitingRetryWhenARunFinishes() {
        when(directory.findStaff("enabled")).thenThrow(new DirectoryAuthenticationException(Reason.UNAVAILABLE));
        audit.run();
        doReturn(Optional.of(account("enabled", true, "FORAF-Receptionists"))).when(directory).findStaff("enabled");

        audit.run();

        verify(retry).cancel(false);
    }

    @Test
    void doesNotScheduleAnythingWhenTheRunFinishes() {
        audit.run();

        verifyNoInteractions(scheduler);
    }

    private static StaffAccount account(String username, boolean enabled, String group) {
        return new StaffAccount(username, username, Set.of(group), enabled);
    }
}
