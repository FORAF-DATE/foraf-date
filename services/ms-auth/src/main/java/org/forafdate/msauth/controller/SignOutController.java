package org.forafdate.msauth.controller;

import jakarta.servlet.http.HttpServletResponse;
import org.forafdate.msauth.error.ApiException;
import org.forafdate.msauth.service.SessionService;
import org.forafdate.msauth.service.SessionCookie;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class SignOutController {

    private final SessionService sessionService;

    private final SessionCookie cookie;

    public SignOutController(SessionService sessionService, SessionCookie cookie) {
        this.cookie = cookie;
        this.sessionService = sessionService;
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> signOut(
            @CookieValue(value = SessionCookie.NAME, required = false) String session,
            @RequestHeader(value = SessionCookie.REQUEST_HEADER, required = false) String requestHeader,
            @RequestHeader(value = "Authorization", required = false) String authorization,
            HttpServletResponse response
    ) {
        if (session != null) {
            SessionCookie.requireRequestHeader(requestHeader);
        }
        try {
            sessionService.revoke(SessionCookie.credential(session, authorization));
        } catch (ApiException exception) {
            response.addHeader(HttpHeaders.SET_COOKIE, cookie.clear().toString());
            throw exception;
        }
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.clear().toString());
        return ResponseEntity.noContent().build();
    }
}
