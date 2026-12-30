package org.forafdate.msauth.dto;

import java.util.UUID;
import org.forafdate.msauth.account.Role;

/** @param userId null until the person has signed in for the first time */
public record StaffAccountResponse(String username, String displayName, Role role, boolean enabled, UUID userId) {
}
