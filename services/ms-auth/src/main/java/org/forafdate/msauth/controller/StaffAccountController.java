package org.forafdate.msauth.controller;

import jakarta.validation.Valid;
import java.util.List;
import org.forafdate.msauth.dto.StaffAccountPasswordRequest;
import org.forafdate.msauth.dto.StaffAccountResponse;
import org.forafdate.msauth.model.UserEntity;
import org.forafdate.msauth.service.SessionCookie;
import org.forafdate.msauth.service.SessionService;
import org.forafdate.msauth.service.StaffAccountService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Administrator-only management of the staff accounts held in the directory. Every call carries the
 * administrator's password, so the body of these requests is never logged or cached.
 */
@RestController
@RequestMapping("/api/auth/staff/accounts")
public class StaffAccountController {

    private final SessionService sessionService;
    private final StaffAccountService staffAccountService;

    public StaffAccountController(SessionService sessionService, StaffAccountService staffAccountService) {
        this.sessionService = sessionService;
        this.staffAccountService = staffAccountService;
    }

    @PostMapping("/list")
    public ResponseEntity<List<StaffAccountResponse>> list(
            @CookieValue(value = SessionCookie.NAME, required = false) String session,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @RequestHeader(value = SessionCookie.REQUEST_HEADER, required = false) String requestHeader,
            @Valid @RequestBody StaffAccountPasswordRequest request) {
        SessionCookie.requireRequestHeader(requestHeader);
        UserEntity administrator = sessionService.requireActiveAccount(SessionCookie.credential(session, authorization));
        return noStore(staffAccountService.list(administrator, request.password()));
    }

    @PostMapping("/{username}/disable")
    public ResponseEntity<StaffAccountResponse> disable(
            @PathVariable String username,
            @CookieValue(value = SessionCookie.NAME, required = false) String session,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @RequestHeader(value = SessionCookie.REQUEST_HEADER, required = false) String requestHeader,
            @Valid @RequestBody StaffAccountPasswordRequest request) {
        return change(username, false, session, authorization, requestHeader, request);
    }

    @PostMapping("/{username}/enable")
    public ResponseEntity<StaffAccountResponse> enable(
            @PathVariable String username,
            @CookieValue(value = SessionCookie.NAME, required = false) String session,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @RequestHeader(value = SessionCookie.REQUEST_HEADER, required = false) String requestHeader,
            @Valid @RequestBody StaffAccountPasswordRequest request) {
        return change(username, true, session, authorization, requestHeader, request);
    }

    private ResponseEntity<StaffAccountResponse> change(String username, boolean enabled, String session,
                                                        String authorization, String requestHeader,
                                                        StaffAccountPasswordRequest request) {
        SessionCookie.requireRequestHeader(requestHeader);
        UserEntity administrator = sessionService.requireActiveAccount(SessionCookie.credential(session, authorization));
        return noStore(staffAccountService.setEnabled(administrator, request.password(), username, enabled));
    }

    private static <T> ResponseEntity<T> noStore(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}
