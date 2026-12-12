package org.forafdate.msauth.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import org.forafdate.msauth.service.SessionCookie;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.CookieValue;
import org.forafdate.msauth.dto.StaffSignInRequest;
import org.forafdate.msauth.dto.StaffSignInResponse;
import org.forafdate.msauth.service.StaffSignInService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.forafdate.msauth.service.SessionService;
import org.forafdate.msauth.account.Role;
import org.forafdate.msauth.model.UserEntity;
import org.forafdate.msauth.error.ApiException;
import org.forafdate.msauth.error.ErrorCode;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth/staff")
public class StaffSignInController {

    private final SessionCookie cookie;
    private final SessionService sessionService;
    private final StaffSignInService staffSignInService;

    public StaffSignInController(StaffSignInService staffSignInService, SessionService sessionService, SessionCookie cookie) {
        this.sessionService = sessionService;
        this.cookie = cookie;
        this.staffSignInService = staffSignInService;
    }

    @PostMapping("/login")
    public ResponseEntity<StaffIdentity> signIn(
            @Valid @RequestBody StaffSignInRequest request,
            @RequestHeader(value = SessionCookie.REQUEST_HEADER, required = false) String requestHeader
    ) {
        SessionCookie.requireRequestHeader(requestHeader);
        StaffSignInResponse result = staffSignInService.signIn(request);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header(HttpHeaders.SET_COOKIE, cookie.issue(result.token()).toString())
                .body(new StaffIdentity(result.id(), result.name(), result.username(), result.role()));
    }

    @GetMapping("/me")
    public ResponseEntity<StaffIdentity> currentStaff(
            @CookieValue(value = SessionCookie.NAME, required = false) String session,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        UserEntity user = sessionService.requireActiveAccount(SessionCookie.credential(session, authorization));
        if (user.getRole() == Role.PATIENT) {
            throw new ApiException(ErrorCode.SESSION_INVALID, null);
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new StaffIdentity(user.getId(), user.getDisplayName(), user.getUsername(), user.getRole()));
    }

    /** The identity of a signed-in staff member; {@code id} is the account id carried as the JWT subject. */
    public record StaffIdentity(UUID id, String name, String username, Role role) {
    }
}
