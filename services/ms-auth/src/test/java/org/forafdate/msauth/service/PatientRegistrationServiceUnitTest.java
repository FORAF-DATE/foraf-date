package org.forafdate.msauth.service;

import org.forafdate.msauth.account.AccountStatus;
import org.forafdate.msauth.account.Role;
import org.forafdate.msauth.dto.PatientRegistrationRequest;
import org.forafdate.msauth.error.ApiException;
import org.forafdate.msauth.error.ErrorCode;
import org.forafdate.msauth.model.UserEntity;
import org.forafdate.msauth.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PatientRegistrationServiceUnitTest {

    private UserRepository userRepository;
    private PasswordEncoder passwordEncoder;
    private PatientRegistrationService service;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        passwordEncoder = mock(PasswordEncoder.class);
        service = new PatientRegistrationService(userRepository, passwordEncoder);
    }

    @Test
    void rejectsMismatchedPasswordsBeforeCheckingOrSavingTheUser() {
        var request = new PatientRegistrationRequest(
                "ana.vera", "Correct Horse 27", "Different Password 28");

        ApiException exception = assertThrows(ApiException.class, () -> service.registerPatient(request));

        assertEquals(ErrorCode.PASSWORD_MISMATCH, exception.code());
        assertEquals("passwordConfirmation", exception.field());
        verifyNoInteractions(userRepository, passwordEncoder);
    }

    @Test
    void registersAnActivePatientWithAnEncodedPassword() {
        var request = new PatientRegistrationRequest(
                "ana.vera", "Correct Horse 27", "Correct Horse 27");
        when(userRepository.existsByUsername("ana.vera")).thenReturn(false);
        when(passwordEncoder.encode("Correct Horse 27")).thenReturn("encoded-password");

        assertEquals("ana.vera", service.registerPatient(request));

        ArgumentCaptor<UserEntity> userCaptor = ArgumentCaptor.forClass(UserEntity.class);
        verify(userRepository).saveAndFlush(userCaptor.capture());
        UserEntity savedUser = userCaptor.getValue();
        assertEquals("ana.vera", savedUser.getUsername());
        assertEquals("encoded-password", savedUser.getPasswordHash());
        assertEquals(Role.PATIENT, savedUser.getRole());
        assertEquals(AccountStatus.ACTIVE, savedUser.getStatus());
        verify(passwordEncoder).encode("Correct Horse 27");
    }

    @Test
    void rejectsAnExistingUsernameWithoutEncodingOrSaving() {
        var request = new PatientRegistrationRequest(
                "ana.vera", "Correct Horse 27", "Correct Horse 27");
        when(userRepository.existsByUsername("ana.vera")).thenReturn(true);

        ApiException exception = assertThrows(ApiException.class, () -> service.registerPatient(request));

        assertEquals(ErrorCode.USERNAME_TAKEN, exception.code());
        assertEquals("username", exception.field());
        verify(userRepository, never()).saveAndFlush(any(UserEntity.class));
        verifyNoInteractions(passwordEncoder);
    }

    @Test
    void mapsConcurrentDuplicateUsernameToTheUsernameTakenError() {
        var request = new PatientRegistrationRequest(
                "ana.vera", "Correct Horse 27", "Correct Horse 27");
        when(userRepository.existsByUsername("ana.vera")).thenReturn(false);
        when(passwordEncoder.encode("Correct Horse 27")).thenReturn("encoded-password");
        doThrow(new DataIntegrityViolationException("duplicate username"))
                .when(userRepository).saveAndFlush(any(UserEntity.class));

        ApiException exception = assertThrows(ApiException.class, () -> service.registerPatient(request));

        assertEquals(ErrorCode.USERNAME_TAKEN, exception.code());
        assertEquals("username", exception.field());
    }
}
