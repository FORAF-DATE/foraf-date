package org.forafdate.msauth.service;

import java.util.Locale;
import java.util.UUID;
import org.forafdate.msauth.account.AccountStatus;
import org.forafdate.msauth.account.Role;
import org.forafdate.msauth.directory.DirectoryAuthenticationException;
import org.forafdate.msauth.directory.DirectoryClient;
import org.forafdate.msauth.directory.DirectoryIdentity;
import org.forafdate.msauth.directory.StaffRoleMapper;
import org.forafdate.msauth.dto.StaffSignInRequest;
import org.forafdate.msauth.dto.StaffSignInResponse;
import org.forafdate.msauth.error.ApiException;
import org.forafdate.msauth.error.ErrorCode;
import org.forafdate.msauth.model.UserEntity;
import org.forafdate.msauth.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Staff sign in: the directory checks the password and gives the groups, which decide the role.
 * The users table keeps one row per person, linked by username, so the account id (the JWT
 * subject) stays the same across sign-ins.
 */
@Service
@Transactional
public class StaffSignInService {

    private final UserRepository userRepository;
    private final DirectoryClient directoryClient;
    private final StaffRoleMapper roleMapper;
    private final SessionService sessionService;

    public StaffSignInService(UserRepository userRepository,
                              DirectoryClient directoryClient,
                              StaffRoleMapper roleMapper,
                              SessionService sessionService) {
        this.userRepository = userRepository;
        this.directoryClient = directoryClient;
        this.roleMapper = roleMapper;
        this.sessionService = sessionService;
    }

    public StaffSignInResponse signIn(StaffSignInRequest request) {
        DirectoryIdentity identity = authenticate(request);
        Role role = roleMapper.roleFor(identity.groups())
                .orElseThrow(() -> new ApiException(ErrorCode.ACCOUNT_TYPE_FORBIDDEN, null));

        String username = identity.username().toLowerCase(Locale.ROOT);
        UserEntity user = userRepository.findByUsername(username)
                .map(existing -> link(existing, role))
                .orElseGet(() -> userRepository.save(
                        new UserEntity(UUID.randomUUID(), username, null, role, AccountStatus.ACTIVE)));

        if (user.getStatus() == AccountStatus.INACTIVE) {
            throw new ApiException(ErrorCode.ACCOUNT_INACTIVE, null);
        }
        if (user.getStatus() == AccountStatus.DISABLED) {
            throw new ApiException(ErrorCode.ACCOUNT_DISABLED, null);
        }

        String token = sessionService.issue(user).token();
        return new StaffSignInResponse(token, user.getId(), user.getUsername(), user.getRole());
    }

    private DirectoryIdentity authenticate(StaffSignInRequest request) {
        try {
            return directoryClient.authenticate(request.username(), request.password());
        } catch (DirectoryAuthenticationException exception) {
            throw switch (exception.reason()) {
                case ACCOUNT_DISABLED -> new ApiException(ErrorCode.ACCOUNT_DISABLED, null);
                case UNAVAILABLE, PERMISSION_DENIED -> new ApiException(ErrorCode.DIRECTORY_UNAVAILABLE, null);
                case INVALID_CREDENTIALS -> new ApiException(ErrorCode.INVALID_CREDENTIALS, null);
            };
        }
    }

    private UserEntity link(UserEntity existing, Role role) {
        if (existing.getRole() == Role.PATIENT) {
            throw new ApiException(ErrorCode.ACCOUNT_TYPE_FORBIDDEN, null);
        }
        existing.linkToDirectory(role);
        return existing;
    }
}
