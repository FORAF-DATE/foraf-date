package org.forafdate.msauth.service;

import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.forafdate.msauth.account.Role;
import org.forafdate.msauth.directory.DirectoryAuthenticationException;
import org.forafdate.msauth.directory.DirectoryClient;
import org.forafdate.msauth.directory.StaffAccount;
import org.forafdate.msauth.directory.StaffRoleMapper;
import org.forafdate.msauth.dto.StaffAccountResponse;
import org.forafdate.msauth.error.ApiException;
import org.forafdate.msauth.error.ErrorCode;
import org.forafdate.msauth.model.UserEntity;
import org.forafdate.msauth.repository.AuthSessionRepository;
import org.forafdate.msauth.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lets an administrator list the receptionist and specialist accounts and enable or disable them.
 * The state lives only in the directory: the administrator's own credentials are used once per
 * request to read or change it, and nothing about it is stored here. Disabling an account also
 * closes its open sessions, so the person is signed out and not only blocked at the next sign-in.
 */
@Service
public class StaffAccountService {

    private final DirectoryClient directoryClient;
    private final StaffRoleMapper roleMapper;
    private final UserRepository userRepository;
    private final AuthSessionRepository authSessionRepository;

    public StaffAccountService(DirectoryClient directoryClient,
                               StaffRoleMapper roleMapper,
                               UserRepository userRepository,
                               AuthSessionRepository authSessionRepository) {
        this.directoryClient = directoryClient;
        this.roleMapper = roleMapper;
        this.userRepository = userRepository;
        this.authSessionRepository = authSessionRepository;
    }

    public List<StaffAccountResponse> list(UserEntity administrator, String password) {
        requireAdministrator(administrator);
        return manageableAccounts(administrator, password).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public StaffAccountResponse setEnabled(UserEntity administrator, String password, String username,
                                           boolean enabled) {
        requireAdministrator(administrator);
        if (administrator.getUsername().equalsIgnoreCase(username)) {
            throw new ApiException(ErrorCode.STAFF_PROTECTED, null);
        }
        Account target = manageableAccounts(administrator, password).stream()
                .filter(account -> account.username().equalsIgnoreCase(username))
                .findFirst()
                .orElseThrow(() -> new ApiException(ErrorCode.STAFF_NOT_FOUND, null));
        if (target.role() == Role.ADMINISTRATOR) {
            throw new ApiException(ErrorCode.STAFF_PROTECTED, null);
        }

        call(() -> directoryClient.setEnabled(administrator.getUsername(), password, target.username(), enabled));
        UUID userId = userId(target.username());
        if (!enabled && userId != null) {
            authSessionRepository.revokeOpenSessions(userId, OffsetDateTime.now());
        }
        return new StaffAccountResponse(target.username(), target.displayName(), target.role(), enabled, userId);
    }

    private UUID userId(String username) {
        return userRepository.findByUsername(username.toLowerCase(Locale.ROOT)).map(UserEntity::getId).orElse(null);
    }

    private List<Account> manageableAccounts(UserEntity administrator, String password) {
        List<StaffAccount> accounts = call(() ->
                directoryClient.listStaff(administrator.getUsername(), password, roleMapper.managedGroups()));
        return accounts.stream()
                .flatMap(account -> roleMapper.roleFor(account.groups())
                        .map(role -> new Account(account.username(), account.displayName(), role, account.enabled()))
                        .stream())
                .filter(account -> account.role() != Role.ADMINISTRATOR)
                .sorted(Comparator.comparing(Account::role).thenComparing(Account::displayName,
                        String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    private static void requireAdministrator(UserEntity user) {
        if (user.getRole() != Role.ADMINISTRATOR) {
            throw new ApiException(ErrorCode.ROLE_FORBIDDEN, null);
        }
    }

    private StaffAccountResponse toResponse(Account account) {
        return new StaffAccountResponse(account.username(), account.displayName(), account.role(), account.enabled(),
                userId(account.username()));
    }

    private static <T> T call(java.util.function.Supplier<T> action) {
        try {
            return action.get();
        } catch (DirectoryAuthenticationException exception) {
            throw switch (exception.reason()) {
                case ACCOUNT_DISABLED -> new ApiException(ErrorCode.ACCOUNT_DISABLED, null);
                case PERMISSION_DENIED -> new ApiException(ErrorCode.DIRECTORY_PERMISSION_DENIED, null);
                case UNAVAILABLE -> new ApiException(ErrorCode.DIRECTORY_UNAVAILABLE, null);
                case INVALID_CREDENTIALS -> new ApiException(ErrorCode.INVALID_CREDENTIALS, "password");
            };
        }
    }

    private static void call(Runnable action) {
        call(() -> {
            action.run();
            return null;
        });
    }

    private record Account(String username, String displayName, Role role, boolean enabled) {
    }
}
