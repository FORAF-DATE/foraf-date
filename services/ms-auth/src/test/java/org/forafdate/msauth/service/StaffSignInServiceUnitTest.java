package org.forafdate.msauth.service;

import java.util.Optional;
import java.util.UUID;
import org.forafdate.msauth.account.AccountStatus;
import org.forafdate.msauth.account.Role;
import org.forafdate.msauth.dto.StaffSignInRequest;
import org.forafdate.msauth.error.ApiException;
import org.forafdate.msauth.error.ErrorCode;
import org.forafdate.msauth.model.UserEntity;
import org.forafdate.msauth.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class StaffSignInServiceUnitTest {

    private UserRepository userRepository;
    private PasswordEncoder passwordEncoder;
    private SessionService sessionService;
    private StaffSignInService service;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        passwordEncoder = mock(PasswordEncoder.class);
        sessionService = mock(SessionService.class);
        service = new StaffSignInService(userRepository, passwordEncoder, sessionService);
    }

    @Test
    void signsInActiveStaffAndReturnsTheirRoleAndDisplayName() {
        UserEntity staff = new UserEntity(UUID.randomUUID(), "staff.user", "stored-hash",
                "Staff User", Role.RECEPTIONIST, AccountStatus.ACTIVE);
        when(userRepository.findByUsername("staff.user")).thenReturn(Optional.of(staff));
        when(passwordEncoder.matches("Correct Horse 27", "stored-hash")).thenReturn(true);
        when(sessionService.issue(staff)).thenReturn(new SessionService.IssuedSession("opaque-token", null));

        var response = service.signIn(new StaffSignInRequest("staff.user", "Correct Horse 27"));

        assertEquals("opaque-token", response.token());
        assertEquals(staff.getId(), response.id());
        assertEquals("Staff User", response.name());
        assertEquals("staff.user", response.username());
        assertEquals(Role.RECEPTIONIST, response.role());
        verify(sessionService).issue(staff);
    }

    @Test
    void rejectsPatientAccountsOnTheStaffSignInRoute() {
        UserEntity patient = user(Role.PATIENT, AccountStatus.ACTIVE);
        when(userRepository.findByUsername("staff.user")).thenReturn(Optional.of(patient));
        when(passwordEncoder.matches("Correct Horse 27", "stored-hash")).thenReturn(true);

        ApiException exception = assertThrows(ApiException.class,
                () -> service.signIn(new StaffSignInRequest("staff.user", "Correct Horse 27")));

        assertEquals(ErrorCode.ACCOUNT_TYPE_FORBIDDEN, exception.code());
        verify(sessionService, never()).issue(any(UserEntity.class));
    }

    @Test
    void rejectsInactiveAndDisabledStaffAccounts() {
        assertRejectedStatus(AccountStatus.INACTIVE, ErrorCode.ACCOUNT_INACTIVE);
        assertRejectedStatus(AccountStatus.DISABLED, ErrorCode.ACCOUNT_DISABLED);
    }

    @Test
    void rejectsAnIncorrectPasswordAsInvalidCredentials() {
        UserEntity staff = user(Role.ADMINISTRATOR, AccountStatus.ACTIVE);
        when(userRepository.findByUsername("staff.user")).thenReturn(Optional.of(staff));
        when(passwordEncoder.matches("wrong", "stored-hash")).thenReturn(false);

        ApiException exception = assertThrows(ApiException.class,
                () -> service.signIn(new StaffSignInRequest("staff.user", "wrong")));

        assertEquals(ErrorCode.INVALID_CREDENTIALS, exception.code());
        verify(sessionService, never()).issue(any(UserEntity.class));
    }

    private void assertRejectedStatus(AccountStatus status, ErrorCode expectedError) {
        UserEntity staff = user(Role.ADMINISTRATOR, status);
        when(userRepository.findByUsername("staff.user")).thenReturn(Optional.of(staff));
        when(passwordEncoder.matches("Correct Horse 27", "stored-hash")).thenReturn(true);

        ApiException exception = assertThrows(ApiException.class,
                () -> service.signIn(new StaffSignInRequest("staff.user", "Correct Horse 27")));

        assertEquals(expectedError, exception.code());
        verify(sessionService, never()).issue(any(UserEntity.class));
    }

    private static UserEntity user(Role role, AccountStatus status) {
        return new UserEntity(UUID.randomUUID(), "staff.user", "stored-hash",
                "Staff User", role, status);
    }
}
