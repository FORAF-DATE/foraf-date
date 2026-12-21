package org.forafdate.msauth.service;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.concurrent.ScheduledFuture;
import org.forafdate.msauth.account.Role;
import org.forafdate.msauth.directory.DirectoryAuthenticationException;
import org.forafdate.msauth.directory.DirectoryClient;
import org.forafdate.msauth.directory.StaffRoleMapper;
import org.forafdate.msauth.repository.AuthSessionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Safety net for the directory notices: shortly after start and then every few hours it asks the directory about
 * each staff account that holds an open session, and ends the sessions of those that are disabled, gone or no
 * longer in any role group. It corrects a notice that never arrived. When the directory cannot answer it ends
 * nothing and tries again after a short delay, so a directory that was not ready at start is not left alone until the
 * next regular run.
 */
@Component
public class DirectorySessionAudit {

    private static final Logger log = LoggerFactory.getLogger(DirectorySessionAudit.class);

    private final AuthSessionRepository authSessionRepository;
    private final DirectoryClient directoryClient;
    private final StaffRoleMapper roleMapper;
    private final DirectorySessionRevoker revoker;
    private final boolean serviceAccountConfigured;
    private final TaskScheduler scheduler;
    private final Duration retryInterval;
    private ScheduledFuture<?> pendingRetry;

    public DirectorySessionAudit(AuthSessionRepository authSessionRepository, DirectoryClient directoryClient,
                                 StaffRoleMapper roleMapper, DirectorySessionRevoker revoker,
                                 @Value("${auth.ldap.service-username:}") String serviceUsername,
                                 TaskScheduler scheduler,
                                 @Value("${auth.directory-audit.retry-interval:5m}") Duration retryInterval) {
        this.authSessionRepository = authSessionRepository;
        this.directoryClient = directoryClient;
        this.roleMapper = roleMapper;
        this.revoker = revoker;
        this.serviceAccountConfigured = !serviceUsername.isBlank();
        this.scheduler = scheduler;
        this.retryInterval = retryInterval;
    }

    @Scheduled(initialDelayString = "${auth.directory-audit.initial-delay:30s}",
            fixedDelayString = "${auth.directory-audit.interval:6h}")
    void run() {
        if (!serviceAccountConfigured) {
            log.debug("The directory audit is off: no service account is configured");
            return;
        }
        int closed = 0;
        try {
            for (String username : authSessionRepository
                    .findUsernamesWithOpenSessionsExcluding(OffsetDateTime.now(), Role.PATIENT)) {
                boolean stillStaff = directoryClient.findStaff(username)
                        .filter(account -> account.enabled() && roleMapper.roleFor(account.groups()).isPresent())
                        .isPresent();
                if (!stillStaff) {
                    closed += revoker.revokeStaffSessions(username);
                }
            }
        } catch (DirectoryAuthenticationException unavailable) {
            log.warn("The directory audit stopped, the directory answered {}", unavailable.reason());
            scheduleRetry();
            return;
        }
        cancelRetry();
        log.info("The directory audit closed {} session(s)", closed);
    }

    /** Only one retry waits at a time, even when the regular run fails while one is already scheduled. */
    private synchronized void scheduleRetry() {
        if (pendingRetry != null && !pendingRetry.isDone()) {
            return;
        }
        pendingRetry = scheduler.schedule(() -> {
            clearRetry();
            run();
        }, Instant.now().plus(retryInterval));
    }

    private synchronized void clearRetry() {
        pendingRetry = null;
    }

    private synchronized void cancelRetry() {
        if (pendingRetry != null) {
            pendingRetry.cancel(false);
            pendingRetry = null;
        }
    }
}
