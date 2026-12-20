package org.forafdate.msauth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.forafdate.msauth.account.AccountStatus;
import org.forafdate.msauth.account.Role;
import org.forafdate.msauth.directory.DirectoryAuthenticationException;
import org.forafdate.msauth.directory.DirectoryAuthenticationException.Reason;
import org.forafdate.msauth.directory.DirectoryClient;
import org.forafdate.msauth.directory.DirectoryIdentity;
import org.forafdate.msauth.directory.StaffRoleMapper;
import org.forafdate.msauth.dto.StaffSignInRequest;
import org.forafdate.msauth.error.ApiException;
import org.forafdate.msauth.error.ErrorCode;
import org.forafdate.msauth.model.UserEntity;
import org.forafdate.msauth.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class StaffSignInServiceUnitTest {

    private static final String PASSWORD = "Correct Horse 27";

    private UserRepository userRepository;
    private DirectoryClient directoryClient;
    private SessionService sessionService;
    private StaffSignInService service;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        directoryClient = mock(DirectoryClient.class);
        sessionService = mock(SessionService.class);
        StaffRoleMapper roleMapper = new StaffRoleMapper("FORAF-Administrators", "FORAF-Receptionists",
                "FORAF-Specialists");
        service = new StaffSignInService(userRepository, directoryClient, roleMapper, sessionService);
    }

    @Test
    void signsInAnExistingStaffMemberKeepingTheirAccountIdAndDroppingTheStoredHash() {
        UserEntity staff = new UserEntity(UUID.randomUUID(), "staff.user", "old-hash",
                Role.OPHTHALMOLOGIST, AccountStatus.ACTIVE);
        directoryAccepts("Staff.User", "FORAF-Receptionists");
        when(userRepository.findByUsername("staff.user")).thenReturn(Optional.of(staff));
        when(sessionService.issue(staff)).thenReturn(new SessionService.IssuedSession("opaque-token", null));

        var response = service.signIn(new StaffSignInRequest("Staff.User", PASSWORD));

        assertEquals("opaque-token", response.token());
        assertEquals(staff.getId(), response.id());
        assertEquals("staff.user", response.username());
        assertEquals(Role.RECEPTIONIST, response.role());
        assertNull(staff.getPasswordHash());
        verify(sessionService).issue(staff);
    }

    @Test
    void createsTheLinkRowOnTheFirstSignIn() {
        directoryAccepts("new.staff", "FORAF-Administrators");
        when(userRepository.findByUsername("new.staff")).thenReturn(Optional.empty());
        when(userRepository.save(any(UserEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(sessionService.issue(any(UserEntity.class)))
                .thenReturn(new SessionService.IssuedSession("opaque-token", null));

        var response = service.signIn(new StaffSignInRequest("new.staff", PASSWORD));

        assertEquals(Role.ADMINISTRATOR, response.role());
        assertEquals("new.staff", response.username());
        verify(userRepository).save(any(UserEntity.class));
    }

    @Test
    void rejectsAStaffMemberWhoBelongsToNoStaffGroup() {
        directoryAccepts("outsider", "Domain Users");

        ApiException exception = assertThrows(ApiException.class,
                () -> service.signIn(new StaffSignInRequest("outsider", PASSWORD)));

        assertEquals(ErrorCode.ACCOUNT_TYPE_FORBIDDEN, exception.code());
        verify(sessionService, never()).issue(any(UserEntity.class));
    }

    @Test
    void rejectsPatientAccountsOnTheStaffSignInRoute() {
        UserEntity patient = new UserEntity(UUID.randomUUID(), "staff.user", "stored-hash",
                Role.PATIENT, AccountStatus.ACTIVE);
        directoryAccepts("staff.user", "FORAF-Receptionists");
        when(userRepository.findByUsername("staff.user")).thenReturn(Optional.of(patient));

        ApiException exception = assertThrows(ApiException.class,
                () -> service.signIn(new StaffSignInRequest("staff.user", PASSWORD)));

        assertEquals(ErrorCode.ACCOUNT_TYPE_FORBIDDEN, exception.code());
        assertEquals("stored-hash", patient.getPasswordHash());
        verify(sessionService, never()).issue(any(UserEntity.class));
    }

    @Test
    void rejectsInactiveAndDisabledStaffAccounts() {
        assertRejectedStatus(AccountStatus.INACTIVE, ErrorCode.ACCOUNT_INACTIVE);
        assertRejectedStatus(AccountStatus.DISABLED, ErrorCode.ACCOUNT_DISABLED);
    }

    @Test
    void mapsTheDirectoryFailuresToTheApiErrors() {
        assertDirectoryFailure(Reason.INVALID_CREDENTIALS, ErrorCode.INVALID_CREDENTIALS);
        assertDirectoryFailure(Reason.ACCOUNT_DISABLED, ErrorCode.ACCOUNT_DISABLED);
        assertDirectoryFailure(Reason.UNAVAILABLE, ErrorCode.DIRECTORY_UNAVAILABLE);
    }

    private void assertRejectedStatus(AccountStatus status, ErrorCode expectedError) {
        UserEntity staff = new UserEntity(UUID.randomUUID(), "staff.user", null, Role.ADMINISTRATOR, status);
        directoryAccepts("staff.user", "FORAF-Administrators");
        when(userRepository.findByUsername("staff.user")).thenReturn(Optional.of(staff));

        ApiException exception = assertThrows(ApiException.class,
                () -> service.signIn(new StaffSignInRequest("staff.user", PASSWORD)));

        assertEquals(expectedError, exception.code());
        verify(sessionService, never()).issue(any(UserEntity.class));
    }

    private void assertDirectoryFailure(Reason reason, ErrorCode expectedError) {
        doThrow(new DirectoryAuthenticationException(reason)).when(directoryClient).authenticate("staff.user", "wrong");

        ApiException exception = assertThrows(ApiException.class,
                () -> service.signIn(new StaffSignInRequest("staff.user", "wrong")));

        assertEquals(expectedError, exception.code());
        verify(sessionService, never()).issue(any(UserEntity.class));
    }

    private void directoryAccepts(String typedUsername, String group) {
        when(directoryClient.authenticate(typedUsername, PASSWORD))
                .thenReturn(new DirectoryIdentity(typedUsername, Set.of(group)));
    }
}
