package org.forafdate.msauth.controller;

import org.forafdate.msauth.service.SessionCookie;
import org.forafdate.msauth.service.SessionService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Lets the other microservices ask whether the session behind a token is still active, whatever its role. */
@RestController
@RequestMapping("/api/auth")
public class SessionStatusController {

    private final SessionService sessionService;

    public SessionStatusController(SessionService sessionService) {
        this.sessionService = sessionService;
    }

    @GetMapping("/session")
    public ResponseEntity<Void> sessionStatus(
            @CookieValue(value = SessionCookie.NAME, required = false) String session,
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        sessionService.requireActiveAccount(SessionCookie.credential(session, authorization));
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }
}
