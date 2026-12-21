package org.foraf.medp.infrastructure.security;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.stereotype.Component;

/**
 * Asks MS-Auth whether the session behind a token is still active, so that a token signed out of MS-Auth stops working
 * here before it expires. An active answer is remembered for a few seconds to keep the load on MS-Auth low; a revoked
 * or unknown session is never cached. While MS-Auth cannot answer, no token is accepted.
 */
@Component
public class AuthSessionStatus {

    private static final int CACHE_LIMIT = 10_000;

    private final URI endpoint;
    private final long cacheMillis;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private final ConcurrentHashMap<String, Long> activeUntil = new ConcurrentHashMap<>();

    public AuthSessionStatus(@Value("${medp.auth.base-url}") String authBaseUrl,
                             @Value("${medp.auth.session-cache-ttl:3s}") Duration cacheTtl) {
        this.endpoint = URI.create(authBaseUrl.replaceAll("/+$", "") + "/api/auth/session");
        this.cacheMillis = cacheTtl.toMillis();
    }

    /**
     * Fails with {@link BadJwtException} when the session was signed out or is unknown (HTTP 401) and with a plain
     * {@link JwtException} when MS-Auth cannot answer (HTTP 503).
     */
    public void requireActive(String sessionId, String token) {
        long now = System.currentTimeMillis();
        Long until = activeUntil.get(sessionId);
        if (until != null && until > now) {
            return;
        }
        HttpRequest request = HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(3))
                .header("Authorization", "Bearer " + token).GET().build();
        try {
            int status = client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
            if (status >= 200 && status < 300) {
                remember(sessionId, now);
                return;
            }
            activeUntil.remove(sessionId);
            if (status == 401 || status == 403) {
                throw new BadJwtException("The session is no longer active");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        } catch (IOException exception) {
            // MS-Auth cannot be reached: the token cannot be confirmed.
        }
        throw new SessionUnavailableException("The session cannot be verified right now");
    }

    private void remember(String sessionId, long now) {
        if (cacheMillis <= 0) {
            return;
        }
        if (activeUntil.size() >= CACHE_LIMIT) {
            activeUntil.values().removeIf(expiry -> expiry <= now);
        }
        if (activeUntil.size() < CACHE_LIMIT) {
            activeUntil.put(sessionId, now + cacheMillis);
        }
    }
}
