package org.foraf.medp.testsupport;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

/**
 * A stand-in for MS-Service-Catalog's public {@code GET /api/v1/services/{id}}. It answers from the services the
 * test registers (anything else is a {@code 404}, like the real catalog does for unknown and inactive services),
 * counts the requests, and can be told to fail or to answer slowly.
 */
public final class CatalogStub {

    private static final String SERVICES_PATH = "/api/v1/services/";

    private final HttpServer server;
    private final Map<UUID, String> services = new ConcurrentHashMap<>();
    private final AtomicInteger requests = new AtomicInteger();
    private volatile int forcedStatus;
    private volatile long delayMillis;

    public CatalogStub() {
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to start the MS-Service-Catalog stub", exception);
        }
        server.createContext(SERVICES_PATH, this::handle);
        server.setExecutor(Executors.newFixedThreadPool(8));
        server.start();
    }

    public String baseUrl() {
        return "http://localhost:" + server.getAddress().getPort();
    }

    public void reset() {
        services.clear();
        requests.set(0);
        forcedStatus = 0;
        delayMillis = 0;
    }

    /** Registers (or replaces) a service as the catalog would show it to an anonymous caller. */
    public void register(UUID id, int durationMinutes, UUID specialtyId, List<UUID> compatibleSpecialtyIds) {
        services.put(id, """
                {"id":"%s","specialtyId":"%s","compatibleSpecialtyIds":[%s],"code":"X","name":"Service",
                 "durationMinutes":%d,"price":10.00,"requiresPreparation":false,"active":true}
                """.formatted(id, specialtyId, compatibleSpecialtyIds.stream().map(uuid -> "\"" + uuid + "\"")
                .collect(Collectors.joining(",")), durationMinutes));
    }

    /** The service is no longer shown, as when it is deactivated. */
    public void remove(UUID id) {
        services.remove(id);
    }

    /** Every request fails with this HTTP status until {@link #reset()}. */
    public void failWith(int status) {
        forcedStatus = status;
    }

    /** Every request is answered only after this delay, which makes the client's read timeout expire. */
    public void answerAfter(long millis) {
        delayMillis = millis;
    }

    /** How many requests reached the stub since the last reset. */
    public int requestCount() {
        return requests.get();
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            requests.incrementAndGet();
            if (delayMillis > 0) {
                try {
                    Thread.sleep(delayMillis);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
            int status;
            String body = "";
            if (forcedStatus > 0) {
                status = forcedStatus;
            } else {
                String id = exchange.getRequestURI().getPath().substring(SERVICES_PATH.length());
                String service = null;
                try {
                    service = services.get(UUID.fromString(id));
                } catch (IllegalArgumentException malformed) {
                    // answered as not found below
                }
                status = service == null ? 404 : 200;
                body = service == null ? "" : service;
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
            if (bytes.length > 0) {
                exchange.getResponseBody().write(bytes);
            }
        }
    }
}
