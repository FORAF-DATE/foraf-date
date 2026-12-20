package org.forafdate.msauth.dto;

import jakarta.validation.constraints.NotBlank;

/** The administrator's own password, which {@code ms-auth} uses once to act on the directory. */
public record StaffAccountPasswordRequest(@NotBlank(message = "REQUIRED") String password) {
}
