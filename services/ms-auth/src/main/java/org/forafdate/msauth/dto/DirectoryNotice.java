package org.forafdate.msauth.dto;

import java.time.Instant;

/**
 * What the directory reports about an account, as sent by the function that reads its security log.
 * {@code account} is the username for the first two events; {@code memberDn} and {@code group} identify the
 * member removed from a group. {@code occurredAt} is when the directory logged the event: only the sessions opened
 * before it are closed, so a notice that arrives late never ends a session that the person opened afterwards.
 * Without it every open session is closed.
 */
public record DirectoryNotice(Event event, String account, String group, String memberDn, Instant occurredAt) {

    public DirectoryNotice(Event event, String account, String group, String memberDn) {
        this(event, account, group, memberDn, null);
    }

    public enum Event {
        ACCOUNT_DISABLED,
        ACCOUNT_DELETED,
        GROUP_MEMBER_REMOVED
    }
}
