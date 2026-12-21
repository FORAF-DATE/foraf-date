package org.forafdate.msauth.service;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import org.forafdate.msauth.directory.DirectoryAuthenticationException;
import org.forafdate.msauth.directory.DirectoryAuthenticationException.Reason;
import org.forafdate.msauth.directory.DirectoryClient;
import org.forafdate.msauth.directory.StaffRoleMapper;
import org.forafdate.msauth.dto.DirectoryNotice;
import org.forafdate.msauth.dto.DirectoryNotice.Event;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DirectoryNoticeServiceUnitTest {

    private static final String MEMBER = "CN=Ana,OU=Users,OU=FORAF,DC=foraf,DC=local";

    private DirectorySessionRevoker revoker;
    private DirectoryClient directory;
    private DirectoryNoticeService service;

    @BeforeEach
    void setUp() {
        revoker = mock(DirectorySessionRevoker.class);
        directory = mock(DirectoryClient.class);
        service = new DirectoryNoticeService(revoker, directory,
                new StaffRoleMapper("FORAF-Administrators", "FORAF-Receptionists", "FORAF-Specialists"));
    }

    @Test
    void aDisabledOrDeletedAccountLosesItsSessions() {
        service.handle(new DirectoryNotice(Event.ACCOUNT_DISABLED, "ana", null, null));
        service.handle(new DirectoryNotice(Event.ACCOUNT_DELETED, "bea", null, null));

        verify(revoker).revokeStaffSessions("ana", null);
        verify(revoker).revokeStaffSessions("bea", null);
    }

    @Test
    void aMemberRemovedFromARoleGroupIsResolvedAndLosesItsSessions() {
        when(directory.usernameOfMember(MEMBER)).thenReturn(Optional.of("ana"));

        service.handle(new DirectoryNotice(Event.GROUP_MEMBER_REMOVED, null, "forAF-receptionists", MEMBER));

        verify(revoker).revokeStaffSessions("ana", null);
    }

    @Test
    void theEventTimeIsHandedToTheRevocation() {
        java.time.Instant happened = java.time.Instant.parse("2026-12-20T10:00:00Z");
        when(directory.usernameOfMember(MEMBER)).thenReturn(Optional.of("ana"));

        service.handle(new DirectoryNotice(Event.ACCOUNT_DISABLED, "bea", null, null, happened));
        service.handle(new DirectoryNotice(Event.GROUP_MEMBER_REMOVED, null, "FORAF-Receptionists", MEMBER, happened));

        verify(revoker).revokeStaffSessions("bea", happened);
        verify(revoker).revokeStaffSessions("ana", happened);
    }

    @Test
    void aMemberRemovedFromAnyOtherGroupChangesNothingAndIsNotLookedUp() {
        service.handle(new DirectoryNotice(Event.GROUP_MEMBER_REMOVED, null, "Printers", MEMBER));

        verify(directory, never()).usernameOfMember(MEMBER);
        verify(revoker, never()).revokeStaffSessions(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void aMemberThatIsGoneIsSkipped() {
        when(directory.usernameOfMember(MEMBER)).thenReturn(Optional.empty());

        service.handle(new DirectoryNotice(Event.GROUP_MEMBER_REMOVED, null, "FORAF-Specialists", MEMBER));

        verify(revoker, never()).revokeStaffSessions(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void aDirectoryThatCannotAnswerLetsTheSenderTryAgain() {
        when(directory.usernameOfMember(MEMBER)).thenThrow(new DirectoryAuthenticationException(Reason.UNAVAILABLE));

        assertThrows(DirectoryAuthenticationException.class, () -> service.handle(
                new DirectoryNotice(Event.GROUP_MEMBER_REMOVED, null, "FORAF-Administrators", MEMBER)));
    }
}
