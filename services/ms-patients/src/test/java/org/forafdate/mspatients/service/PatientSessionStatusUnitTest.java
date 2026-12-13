package org.forafdate.mspatients.service;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.forafdate.mspatients.error.ProfileRequestException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PatientSessionStatusUnitTest {

    private final AtomicInteger authStatus = new AtomicInteger(200);
    private final AtomicReference<String> requested = new AtomicReference<>();
    private HttpServer auth;
    private PatientSessionStatus sessions;

    @BeforeEach
    void startAuth() throws IOException {
        auth = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        auth.createContext("/", exchange -> {
            requested.set(exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath()
                    + " " + exchange.getRequestHeaders().getFirst("Authorization"));
            exchange.sendResponseHeaders(authStatus.get(), -1);
            exchange.close();
        });
        auth.start();
        sessions = new PatientSessionStatus("http://localhost:" + auth.getAddress().getPort() + "/");
    }

    @AfterEach
    void stopAuth() {
        auth.stop(0);
    }

    @Test
    void asksAuthAboutTheCallersTokenAndAcceptsAnActiveSession() {
        assertDoesNotThrow(() -> sessions.requireActive("Bearer abc"));

        assertEquals("GET /api/auth/patients/me Bearer abc", requested.get());
    }

    @Test
    void rejectsASessionThatAuthNoLongerAccepts() {
        for (int status : new int[] {401, 403}) {
            authStatus.set(status);

            assertFailure(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED");
        }
    }

    @Test
    void doesNotLetTheCallerInWhenAuthAnswersWithAnError() {
        authStatus.set(500);

        assertFailure(HttpStatus.SERVICE_UNAVAILABLE, "SESSION_UNAVAILABLE");
    }

    @Test
    void doesNotLetTheCallerInWhenAuthCannotBeReached() {
        auth.stop(0);

        assertFailure(HttpStatus.SERVICE_UNAVAILABLE, "SESSION_UNAVAILABLE");
    }

    private void assertFailure(HttpStatus status, String code) {
        ProfileRequestException failure = assertThrows(ProfileRequestException.class,
                () -> sessions.requireActive("Bearer abc"));

        assertEquals(status, failure.status());
        assertEquals(code, failure.getMessage());
    }
}
