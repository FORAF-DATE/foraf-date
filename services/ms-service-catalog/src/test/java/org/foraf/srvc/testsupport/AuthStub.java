package org.foraf.srvc.testsupport;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/** A stand-in for the MS-Auth session check: every token is active until the test revokes it or forces a status. */
public final class AuthStub {

    public static final AuthStub INSTANCE = new AuthStub();

    private final HttpServer server;
    private final Set<String> revoked = ConcurrentHashMap.newKeySet();
    private final AtomicInteger calls = new AtomicInteger();
    private volatile int forcedStatus;

    private AuthStub() {
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to start the MS-Auth stub", exception);
        }
        server.createContext("/api/auth/session", this::handle);
        server.setExecutor(Executors.newFixedThreadPool(4));
        server.start();
    }

    public String baseUrl() {
        return "http://localhost:" + server.getAddress().getPort();
    }

    public void revoke(String token) {
        revoked.add(token);
    }

    /** Every answer is this HTTP status until {@link #reset()}. */
    public void failWith(int status) {
        forcedStatus = status;
    }

    public int calls() {
        return calls.get();
    }

    public void reset() {
        revoked.clear();
        forcedStatus = 0;
        calls.set(0);
    }

    private void handle(HttpExchange exchange) throws IOException {
        calls.incrementAndGet();
        String header = exchange.getRequestHeaders().getFirst("Authorization");
        String token = header != null && header.startsWith("Bearer ") ? header.substring(7) : "";
        int status = forcedStatus != 0 ? forcedStatus : revoked.contains(token) ? 401 : 204;
        exchange.sendResponseHeaders(status, -1);
        exchange.close();
    }
}
