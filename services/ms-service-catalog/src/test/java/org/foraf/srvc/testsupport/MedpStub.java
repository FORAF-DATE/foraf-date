package org.foraf.srvc.testsupport;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

/**
 * A stand-in for MS-Medical-Professionals' specialist read API. It records every request, answers from the
 * specialists registered by the test, and can be told to fail or to answer slowly.
 */
public final class MedpStub {

    private static final String BASE_PATH = "/api/v1/medical-professionals/specialists";
    private static final ObjectMapper JSON = new ObjectMapper();

    /** A registered specialist; {@code status} is {@code ACTIVE} or {@code INACTIVE}. */
    public record Specialist(UUID id, String fullName, String status, List<UUID> specialtyIds,
                             List<UUID> serviceIds) {
    }

    /** A request the catalog made to the stub. */
    public record Request(String path, String query, String authorization, String correlationId) {
    }

    private final HttpServer server;
    private final Map<UUID, Specialist> specialists = new ConcurrentHashMap<>();
    private final List<Request> requests = new CopyOnWriteArrayList<>();
    private volatile int forcedStatus;
    private volatile long delayMillis;

    public MedpStub() {
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to start the MS-Medical-Professionals stub", exception);
        }
        server.createContext(BASE_PATH, this::handle);
        server.setExecutor(Executors.newFixedThreadPool(8));
        server.start();
    }

    public String baseUrl() {
        return "http://localhost:" + server.getAddress().getPort();
    }

    public void reset() {
        specialists.clear();
        requests.clear();
        forcedStatus = 0;
        delayMillis = 0;
    }

    public Specialist register(String fullName, boolean active, UUID... specialtyIds) {
        Specialist specialist = new Specialist(UUID.randomUUID(), fullName, active ? "ACTIVE" : "INACTIVE",
                List.of(specialtyIds), List.of());
        specialists.put(specialist.id(), specialist);
        return specialist;
    }

    /** The specialist from now on attends only these services. */
    public void select(Specialist specialist, UUID... serviceIds) {
        specialists.put(specialist.id(), new Specialist(specialist.id(), specialist.fullName(), specialist.status(),
                specialist.specialtyIds(), List.of(serviceIds)));
    }

    /** Every request fails with this HTTP status until {@link #reset()}. */
    public void failWith(int status) {
        forcedStatus = status;
    }

    /** Every request is answered only after this delay, which makes the catalog's read timeout expire. */
    public void answerAfter(long millis) {
        delayMillis = millis;
    }

    public List<Request> requests() {
        return List.copyOf(requests);
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            requests.add(new Request(exchange.getRequestURI().getPath(), exchange.getRequestURI().getRawQuery(),
                    exchange.getRequestHeaders().getFirst("Authorization"),
                    exchange.getRequestHeaders().getFirst("X-Correlation-Id")));
            sleep(delayMillis);
            if (forcedStatus > 0) {
                respond(exchange, forcedStatus, "");
            } else if (exchange.getRequestHeaders().getFirst("Authorization") == null) {
                respond(exchange, 401, "");
            } else {
                answer(exchange);
            }
        }
    }

    private void answer(HttpExchange exchange) throws IOException {
        String rest = exchange.getRequestURI().getPath().substring(BASE_PATH.length());
        if (rest.isEmpty()) {
            Map<String, String> query = query(exchange.getRequestURI().getRawQuery());
            List<Map<String, Object>> body = new ArrayList<>();
            for (Specialist specialist : specialists.values()) {
                boolean specialtyMatches = !query.containsKey("specialtyId")
                        || specialist.specialtyIds().toString().contains(query.get("specialtyId"));
                boolean statusMatches = !query.containsKey("status") || specialist.status().equals(query.get("status"));
                if (specialtyMatches && statusMatches) {
                    body.add(json(specialist));
                }
            }
            respond(exchange, 200, JSON.writeValueAsString(body));
            return;
        }
        try {
            Specialist specialist = specialists.get(UUID.fromString(rest.substring(1)));
            if (specialist == null) {
                respond(exchange, 404, "");
            } else {
                respond(exchange, 200, JSON.writeValueAsString(json(specialist)));
            }
        } catch (IllegalArgumentException exception) {
            respond(exchange, 400, "");
        }
    }

    private static Map<String, Object> json(Specialist specialist) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", specialist.id());
        body.put("fullName", specialist.fullName());
        body.put("status", specialist.status());
        body.put("specialties", specialist.specialtyIds().stream()
                .map(id -> Map.of("id", id, "name", "Specialty " + id)).toList());
        body.put("services", specialist.serviceIds().stream().map(id -> Map.of("id", id)).toList());
        return body;
    }

    private static Map<String, String> query(String rawQuery) {
        Map<String, String> values = new LinkedHashMap<>();
        if (rawQuery != null) {
            for (String pair : rawQuery.split("&")) {
                String[] parts = pair.split("=", 2);
                values.put(URLDecoder.decode(parts[0], StandardCharsets.UTF_8),
                        parts.length > 1 ? URLDecoder.decode(parts[1], StandardCharsets.UTF_8) : "");
            }
        }
        return values;
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
        if (bytes.length > 0) {
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        }
    }

    private static void sleep(long millis) {
        if (millis > 0) {
            try {
                Thread.sleep(millis);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
