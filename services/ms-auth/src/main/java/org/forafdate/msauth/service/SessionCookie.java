package org.forafdate.msauth.service;

import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class SessionCookie {
    public static final String NAME = "foraf_session";
    public static final String REQUEST_HEADER = "X-Session-Request";

    private final boolean secure;
    private final String sameSite;
    private final Duration ttl;

    public SessionCookie(@Value("${auth.cookie.secure:false}") boolean secure,
                         @Value("${auth.cookie.same-site:Lax}") String sameSite,
                         @Value("${auth.session.ttl-minutes}") long ttlMinutes) {
        if (!"Lax".equals(sameSite) && !"Strict".equals(sameSite) && !("None".equals(sameSite) && secure)) {
            throw new IllegalArgumentException("Cookie SameSite must be Lax, Strict, or None with Secure");
        }
        this.secure = secure;
        this.sameSite = sameSite;
        this.ttl = Duration.ofMinutes(ttlMinutes);
    }

    public ResponseCookie issue(String token) {
        return cookie(token, ttl);
    }

    public ResponseCookie clear() {
        return cookie("", Duration.ZERO);
    }

    private ResponseCookie cookie(String value, Duration age) {
        return ResponseCookie.from(NAME, value).httpOnly(true).secure(secure)
                .sameSite(sameSite).path("/").maxAge(age).build();
    }

    public static String credential(String cookie, String authorization) {
        return cookie == null ? authorization : "Bearer " + cookie;
    }

    public static void requireRequestHeader(String value) {
        if (!"1".equals(value)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Session request header required");
        }
    }
}
