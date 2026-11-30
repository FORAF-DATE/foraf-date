package org.forafdate.msauth.service;

import org.forafdate.msauth.account.AccountStatus;
import org.forafdate.msauth.account.Role;
import org.forafdate.msauth.dto.PatientSignInRequest;
import org.forafdate.msauth.dto.PatientSignInResponse;
import org.forafdate.msauth.error.ApiException;
import org.forafdate.msauth.error.ErrorCode;
import org.forafdate.msauth.model.UserEntity;
import org.forafdate.msauth.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class PatientSignInService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final SessionService sessionService;

    public PatientSignInService(UserRepository userRepository,
                                PasswordEncoder passwordEncoder,
                                SessionService sessionService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.sessionService = sessionService;
    }

    public PatientSignInResponse signIn(PatientSignInRequest request) {
        UserEntity user = userRepository.findByUsername(request.username())
                .orElseThrow(() -> new ApiException(ErrorCode.INVALID_CREDENTIALS, null));
        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS, null);
        }
        if (user.getStatus() == AccountStatus.INACTIVE) {
            throw new ApiException(ErrorCode.ACCOUNT_INACTIVE, null);
        }
        if (user.getStatus() == AccountStatus.DISABLED) {
            throw new ApiException(ErrorCode.ACCOUNT_DISABLED, null);
        }
        if (user.getRole() != Role.PATIENT) {
            throw new ApiException(ErrorCode.ACCOUNT_TYPE_FORBIDDEN, null);
        }
        return new PatientSignInResponse(sessionService.issue(user).token(), user.getUsername());
    }
}
