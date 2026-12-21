package org.forafdate.msauth.service;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Locale;
import org.forafdate.msauth.account.Role;
import org.forafdate.msauth.repository.AuthSessionRepository;
import org.forafdate.msauth.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Ends the open sessions of a staff account because the directory no longer vouches for it. */
@Service
public class DirectorySessionRevoker {

    private final UserRepository userRepository;
    private final AuthSessionRepository authSessionRepository;

    public DirectorySessionRevoker(UserRepository userRepository, AuthSessionRepository authSessionRepository) {
        this.userRepository = userRepository;
        this.authSessionRepository = authSessionRepository;
    }

    /** Closes every open session of the account. */
    public int revokeStaffSessions(String username) {
        return revokeStaffSessions(username, null);
    }

    /**
     * Closes the open sessions of the account that were opened before {@code createdBefore}, or all of them when it is
     * null. Patients never come from the directory, so their sessions are left alone.
     */
    @Transactional
    public int revokeStaffSessions(String username, Instant createdBefore) {
        if (username == null || username.isBlank()) {
            return 0;
        }
        OffsetDateTime now = OffsetDateTime.now();
        return userRepository.findByUsername(username.toLowerCase(Locale.ROOT))
                .filter(user -> user.getRole() != Role.PATIENT)
                .map(user -> createdBefore == null
                        ? authSessionRepository.revokeOpenSessions(user.getId(), now)
                        : authSessionRepository.revokeOpenSessionsCreatedBefore(
                                user.getId(), now, createdBefore.atOffset(ZoneOffset.UTC)))
                .orElse(0);
    }
}
