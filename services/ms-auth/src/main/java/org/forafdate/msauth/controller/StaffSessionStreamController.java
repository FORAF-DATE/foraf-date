package org.forafdate.msauth.controller;

import org.forafdate.msauth.service.SessionCookie;
import org.forafdate.msauth.service.StaffSessionStream;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** Server-Sent Events stream that announces the end of the caller's own staff session. */
@RestController
@RequestMapping("/api/auth/staff/session")
public class StaffSessionStreamController {

    private final StaffSessionStream stream;

    public StaffSessionStreamController(StaffSessionStream stream) {
        this.stream = stream;
    }

    @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(
            @CookieValue(value = SessionCookie.NAME, required = false) String session,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return stream.subscribe(SessionCookie.credential(session, authorization));
    }
}
