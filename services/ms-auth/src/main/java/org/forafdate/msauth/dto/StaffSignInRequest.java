package org.forafdate.msauth.dto;

import jakarta.validation.constraints.NotBlank;

public record StaffSignInRequest(
        @NotBlank(message = "REQUIRED") String username,
        @NotBlank(message = "REQUIRED") String password
) {
}
