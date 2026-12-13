package org.forafdate.msauth.service;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseCookie;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SessionCookieUnitTest {

    @Test
    void issuesAnHttpOnlyCookieThatLivesAsLongAsTheSession() {
        ResponseCookie cookie = new SessionCookie(true, "None", 30).issue("abc");

        assertEquals("abc", cookie.getValue());
        assertTrue(cookie.isHttpOnly());
        assertTrue(cookie.isSecure());
        assertEquals("None", cookie.getSameSite());
        assertEquals("/", cookie.getPath());
        assertEquals(Duration.ofMinutes(30), cookie.getMaxAge());
    }

    @Test
    void clearsTheCookieByExpiringIt() {
        ResponseCookie cookie = new SessionCookie(false, "Lax", 30).clear();

        assertEquals("", cookie.getValue());
        assertEquals(Duration.ZERO, cookie.getMaxAge());
    }

    @Test
    void refusesSameSiteSettingsThatWouldExposeTheCookie() {
        assertThrows(IllegalArgumentException.class, () -> new SessionCookie(false, "None", 30));
        assertThrows(IllegalArgumentException.class, () -> new SessionCookie(true, "anything", 30));
        assertDoesNotThrow(() -> new SessionCookie(false, "Strict", 30));
    }

    @Test
    void prefersTheCookieOverTheAuthorizationHeader() {
        assertEquals("Bearer from-cookie", SessionCookie.credential("from-cookie", "Bearer from-header"));
        assertEquals("Bearer from-header", SessionCookie.credential(null, "Bearer from-header"));
    }

    @Test
    void requiresTheSessionRequestHeader() {
        assertDoesNotThrow(() -> SessionCookie.requireRequestHeader("1"));
        assertThrows(ResponseStatusException.class, () -> SessionCookie.requireRequestHeader(null));
        assertThrows(ResponseStatusException.class, () -> SessionCookie.requireRequestHeader("0"));
    }
}
