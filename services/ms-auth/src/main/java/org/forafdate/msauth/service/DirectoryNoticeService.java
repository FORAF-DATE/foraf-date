package org.forafdate.msauth.service;

import org.forafdate.msauth.directory.DirectoryClient;
import org.forafdate.msauth.directory.StaffRoleMapper;
import org.forafdate.msauth.dto.DirectoryNotice;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Acts on what the directory reports: a disabled or deleted account, or a member removed from a role group. */
@Service
public class DirectoryNoticeService {

    private static final Logger log = LoggerFactory.getLogger(DirectoryNoticeService.class);

    private final DirectorySessionRevoker revoker;
    private final DirectoryClient directoryClient;
    private final StaffRoleMapper roleMapper;

    public DirectoryNoticeService(DirectorySessionRevoker revoker, DirectoryClient directoryClient,
                                  StaffRoleMapper roleMapper) {
        this.revoker = revoker;
        this.directoryClient = directoryClient;
        this.roleMapper = roleMapper;
    }

    /**
     * @return how many sessions were closed
     * @throws org.forafdate.msauth.directory.DirectoryAuthenticationException when a member has to be resolved and
     *         the directory cannot answer, so the sender can try again
     */
    public int handle(DirectoryNotice notice) {
        int closed = switch (notice.event()) {
            case ACCOUNT_DISABLED, ACCOUNT_DELETED ->
                    revoker.revokeStaffSessions(notice.account(), notice.occurredAt());
            case GROUP_MEMBER_REMOVED -> roleMapper.isRoleGroup(notice.group())
                    ? directoryClient.usernameOfMember(notice.memberDn())
                            .map(username -> revoker.revokeStaffSessions(username, notice.occurredAt())).orElse(0)
                    : 0;
        };
        log.info("Directory notice {} closed {} session(s)", notice.event(), closed);
        return closed;
    }
}
