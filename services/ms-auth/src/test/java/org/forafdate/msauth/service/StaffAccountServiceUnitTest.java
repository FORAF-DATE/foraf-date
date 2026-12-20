package org.forafdate.msauth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.forafdate.msauth.account.AccountStatus;
import org.forafdate.msauth.account.Role;
import org.forafdate.msauth.directory.DirectoryAuthenticationException;
import org.forafdate.msauth.directory.DirectoryAuthenticationException.Reason;
import org.forafdate.msauth.directory.DirectoryClient;
import org.forafdate.msauth.directory.StaffAccount;
import org.forafdate.msauth.directory.StaffRoleMapper;
import org.forafdate.msauth.dto.StaffAccountResponse;
import org.forafdate.msauth.error.ApiException;
import org.forafdate.msauth.error.ErrorCode;
import org.forafdate.msauth.model.UserEntity;
import org.forafdate.msauth.repository.AuthSessionRepository;
import org.forafdate.msauth.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class StaffAccountServiceUnitTest {

    private static final String PASSWORD = "Correct Horse 27";

    private final UserEntity administrator =
            new UserEntity(UUID.randomUUID(), "admin.user", null, Role.ADMINISTRATOR, AccountStatus.ACTIVE);

    private DirectoryClient directoryClient;
    private UserRepository userRepository;
    private AuthSessionRepository authSessionRepository;
    private StaffAccountService service;

    @BeforeEach
    void setUp() {
        directoryClient = mock(DirectoryClient.class);
        userRepository = mock(UserRepository.class);
        authSessionRepository = mock(AuthSessionRepository.class);
        StaffRoleMapper roleMapper = new StaffRoleMapper("FORAF-Administrators", "FORAF-Receptionists",
                "FORAF-Specialists");
        service = new StaffAccountService(directoryClient, roleMapper, userRepository, authSessionRepository);
        when(directoryClient.listStaff(eq("admin.user"), eq(PASSWORD), any())).thenReturn(List.of(
                new StaffAccount("spec.two", "Specialist Two", Set.of("FORAF-Specialists"), true),
                new StaffAccount("recep", "Receptionist", Set.of("FORAF-Receptionists"), false),
                new StaffAccount("spec.one", "Specialist One", Set.of("FORAF-Specialists"), true),
                new StaffAccount("both", "Both Groups", Set.of("FORAF-Specialists", "FORAF-Administrators"), true)));
    }

    @Test
    void listsTheStaffWithTheirRoleAndStateLeavingOutAdministrators() {
        List<StaffAccountResponse> accounts = service.list(administrator, PASSWORD);

        assertEquals(List.of("recep", "spec.one", "spec.two"),
                accounts.stream().map(StaffAccountResponse::username).toList());
        assertEquals(Role.RECEPTIONIST, accounts.get(0).role());
        assertEquals(false, accounts.get(0).enabled());
        assertEquals(Role.OPHTHALMOLOGIST, accounts.get(1).role());
    }

    @Test
    void refusesEveryActionToAnyoneWhoIsNotAnAdministrator() {
        UserEntity receptionist =
                new UserEntity(UUID.randomUUID(), "recep", null, Role.RECEPTIONIST, AccountStatus.ACTIVE);

        assertEquals(ErrorCode.ROLE_FORBIDDEN,
                assertThrows(ApiException.class, () -> service.list(receptionist, PASSWORD)).code());
        assertEquals(ErrorCode.ROLE_FORBIDDEN,
                assertThrows(ApiException.class,
                        () -> service.setEnabled(receptionist, PASSWORD, "spec.one", false)).code());
        verify(directoryClient, never()).setEnabled(any(), any(), any(), org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    void reportsAWrongAdministratorPasswordOnThePasswordField() {
        when(directoryClient.listStaff(eq("admin.user"), eq("wrong"), any()))
                .thenThrow(new DirectoryAuthenticationException(Reason.INVALID_CREDENTIALS));

        ApiException exception = assertThrows(ApiException.class, () -> service.list(administrator, "wrong"));

        assertEquals(ErrorCode.INVALID_CREDENTIALS, exception.code());
        assertEquals("password", exception.field());
    }

    @Test
    void disablesTheAccountInTheDirectoryAndClosesItsOpenSessions() {
        UUID accountId = UUID.randomUUID();
        when(userRepository.findByUsername("spec.one")).thenReturn(Optional.of(
                new UserEntity(accountId, "spec.one", null, Role.OPHTHALMOLOGIST, AccountStatus.ACTIVE)));

        StaffAccountResponse response = service.setEnabled(administrator, PASSWORD, "Spec.One", false);

        assertEquals("spec.one", response.username());
        assertEquals(false, response.enabled());
        verify(directoryClient).setEnabled("admin.user", PASSWORD, "spec.one", false);
        verify(authSessionRepository).revokeOpenSessions(eq(accountId), any());
    }

    @Test
    void disablesAnAccountThatNeverSignedInWithoutLookingForSessions() {
        when(userRepository.findByUsername("spec.one")).thenReturn(Optional.empty());

        service.setEnabled(administrator, PASSWORD, "spec.one", false);

        verify(directoryClient).setEnabled("admin.user", PASSWORD, "spec.one", false);
        verify(authSessionRepository, never()).revokeOpenSessions(any(), any());
    }

    @Test
    void enablesTheAccountWithoutTouchingSessions() {
        StaffAccountResponse response = service.setEnabled(administrator, PASSWORD, "recep", true);

        assertEquals(true, response.enabled());
        assertEquals(Role.RECEPTIONIST, response.role());
        verify(directoryClient).setEnabled("admin.user", PASSWORD, "recep", true);
        verify(authSessionRepository, never()).revokeOpenSessions(any(), any());
    }

    @Test
    void protectsTheAdministratorAndAnyoneInTheAdministratorsGroup() {
        assertEquals(ErrorCode.STAFF_PROTECTED,
                assertThrows(ApiException.class,
                        () -> service.setEnabled(administrator, PASSWORD, "Admin.User", false)).code());
        assertEquals(ErrorCode.STAFF_NOT_FOUND,
                assertThrows(ApiException.class,
                        () -> service.setEnabled(administrator, PASSWORD, "both", false)).code());
        verify(directoryClient, never()).setEnabled(any(), any(), any(), org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    void answersNotFoundForAnAccountOutsideTheStaffGroups() {
        ApiException exception = assertThrows(ApiException.class,
                () -> service.setEnabled(administrator, PASSWORD, "stranger", false));

        assertEquals(ErrorCode.STAFF_NOT_FOUND, exception.code());
    }

    @Test
    void reportsWhenTheDirectoryDoesNotLetTheAdministratorChangeTheAccount() {
        doThrow(new DirectoryAuthenticationException(Reason.PERMISSION_DENIED))
                .when(directoryClient).setEnabled("admin.user", PASSWORD, "spec.one", false);

        ApiException exception = assertThrows(ApiException.class,
                () -> service.setEnabled(administrator, PASSWORD, "spec.one", false));

        assertEquals(ErrorCode.DIRECTORY_PERMISSION_DENIED, exception.code());
        verify(authSessionRepository, never()).revokeOpenSessions(any(), any());
    }
}
