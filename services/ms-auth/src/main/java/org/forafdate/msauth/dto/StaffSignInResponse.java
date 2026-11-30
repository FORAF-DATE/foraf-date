package org.forafdate.msauth.dto;

import org.forafdate.msauth.account.Role;


public record StaffSignInResponse(
        String token,
        String name,
        String username,
        Role role
) {
}
