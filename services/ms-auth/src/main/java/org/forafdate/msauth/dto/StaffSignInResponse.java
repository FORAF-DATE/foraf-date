package org.forafdate.msauth.dto;

import java.util.UUID;
import org.forafdate.msauth.account.Role;


public record StaffSignInResponse(
        String token,
        UUID id,
        String username,
        Role role
) {
}
