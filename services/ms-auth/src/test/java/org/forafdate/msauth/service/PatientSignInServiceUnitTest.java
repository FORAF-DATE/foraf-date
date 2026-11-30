package org.forafdate.msauth.service;

import java.util.Optional;
import java.util.UUID;
import org.forafdate.msauth.account.AccountStatus;
import org.forafdate.msauth.account.Role;
import org.forafdate.msauth.dto.PatientSignInRequest;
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

class PatientSignInServiceUnitTest {

    private UserRepository userRepository;
    private PasswordEncoder passwordEncoder;
    private SessionService sessionService;
    private PatientSignInService service;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        passwordEncoder = mock(PasswordEncoder.class);
        sessionService = mock(SessionService.class);
        service = new PatientSignInService(userRepository, passwordEncoder, sessionService);
    }

    @Test
    void signsInAnActivePatientAndReturnsTheIssuedToken() {
        UserEntity patient = user(Role.PATIENT, AccountStatus.ACTIVE);
        when(userRepository.findByUsername("ana.vera")).thenReturn(Optional.of(patient));
        when(passwordEncoder.matches("Correct Horse 27", "stored-hash")).thenReturn(true);
        when(sessionService.issue(patient)).thenReturn(new SessionService.IssuedSession("opaque-token", null));

        var response = service.signIn(new PatientSignInRequest("ana.vera", "Correct Horse 27"));

        assertEquals("opaque-token", response.token());
        assertEquals("ana.vera", response.username());
        verify(sessionService).issue(patient);
    }

    @Test
    void rejectsAnUnknownUsernameAsInvalidCredentials() {
        when(userRepository.findByUsername("unknown")).thenReturn(Optional.empty());

        ApiException exception = assertThrows(ApiException.class,
                () -> service.signIn(new PatientSignInRequest("unknown", "Correct Horse 27")));

        assertEquals(ErrorCode.INVALID_CREDENTIALS, exception.code());
        verify(sessionService, never()).issue(any(UserEntity.class));
    }

    @Test
    void rejectsAnIncorrectPasswordAsInvalidCredentials() {
        UserEntity patient = user(Role.PATIENT, AccountStatus.ACTIVE);
        when(userRepository.findByUsername("ana.vera")).thenReturn(Optional.of(patient));
        when(passwordEncoder.matches("wrong", "stored-hash")).thenReturn(false);

        ApiException exception = assertThrows(ApiException.class,
                () -> service.signIn(new PatientSignInRequest("ana.vera", "wrong")));

        assertEquals(ErrorCode.INVALID_CREDENTIALS, exception.code());
        verify(sessionService, never()).issue(any(UserEntity.class));
    }

    @Test
    void rejectsInactiveAndDisabledPatients() {
        assertRejectedStatus(AccountStatus.INACTIVE, ErrorCode.ACCOUNT_INACTIVE);
        assertRejectedStatus(AccountStatus.DISABLED, ErrorCode.ACCOUNT_DISABLED);
    }

    @Test
    void rejectsAStaffAccountOnThePatientSignInRoute() {
        UserEntity staff = user(Role.RECEPTIONIST, AccountStatus.ACTIVE);
        when(userRepository.findByUsername("ana.vera")).thenReturn(Optional.of(staff));
        when(passwordEncoder.matches("Correct Horse 27", "stored-hash")).thenReturn(true);

        ApiException exception = assertThrows(ApiException.class,
                () -> service.signIn(new PatientSignInRequest("ana.vera", "Correct Horse 27")));

        assertEquals(ErrorCode.ACCOUNT_TYPE_FORBIDDEN, exception.code());
        verify(sessionService, never()).issue(any(UserEntity.class));
    }

    private void assertRejectedStatus(AccountStatus status, ErrorCode expectedError) {
        UserEntity patient = user(Role.PATIENT, status);
        when(userRepository.findByUsername("ana.vera")).thenReturn(Optional.of(patient));
        when(passwordEncoder.matches("Correct Horse 27", "stored-hash")).thenReturn(true);

        ApiException exception = assertThrows(ApiException.class,
                () -> service.signIn(new PatientSignInRequest("ana.vera", "Correct Horse 27")));

        assertEquals(expectedError, exception.code());
        verify(sessionService, never()).issue(any(UserEntity.class));
    }

    private static UserEntity user(Role role, AccountStatus status) {
        return new UserEntity(UUID.randomUUID(), "ana.vera", "stored-hash", role, status);
    }
}
