package org.forafdate.msauth.dto;

import org.forafdate.msauth.account.Role;

public record StaffAccountResponse(String username, String displayName, Role role, boolean enabled) {
}
