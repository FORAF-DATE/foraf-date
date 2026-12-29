package org.foraf.appt.testsupport;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A stand-in for the services MS-Appointments calls: the session check of MS-Auth and the reads of Service Catalog,
 * Medical Professionals and Patients. Internal reads are refused without the shared secret of their service.
 */
public final class PlatformStub {

    public static final String CATALOG_SECRET = "catalog-test-secret";
    public static final String MEDP_SECRET = "medp-test-secret";
    public static final String PATIENTS_SECRET = "patients-test-secret";
    public static final ZoneId CLINIC_ZONE = ZoneId.of("America/Guayaquil");

    /** The part of the platform that {@link #fail(Dependency)} takes down. */
    public enum Dependency { AUTH, CATALOG, MEDP, PATIENTS, PAYMENTS }

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern SPECIALISTS_OF = Pattern.compile("/internal/v1/services/([^/]+)/specialists");
    private static final Pattern SERVICE = Pattern.compile("/internal/v1/services/([^/]+)");
    private static final Pattern SLOTS =
            Pattern.compile("/internal/v1/medical-professionals/specialists/([^/]+)/available-slots");

    private final HttpServer server;
    private final Map<UUID, List<UUID>> specialistsByService = new ConcurrentHashMap<>();
    private final Map<UUID, List<Instant>> slotsBySpecialist = new ConcurrentHashMap<>();
    private final Map<String, UUID> ownProfiles = new ConcurrentHashMap<>();
    private final Set<UUID> withoutProfile = ConcurrentHashMap.newKeySet();
    private final Set<Dependency> failing = ConcurrentHashMap.newKeySet();

    public PlatformStub() {
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to start the platform stub", exception);
        }
        server.createContext("/", this::handle);
        server.setExecutor(Executors.newFixedThreadPool(8));
        server.start();
    }

    public String baseUrl() {
        return "http://localhost:" + server.getAddress().getPort();
    }

    /** The standard price the catalog answers with. */
    private volatile String price = "15.00";

    public void price(String amount) {
        price = amount;
    }

    public void reset() {
        price = "15.00";
        specialistsByService.clear();
        slotsBySpecialist.clear();
        ownProfiles.clear();
        withoutProfile.clear();
        failing.clear();
    }

    public void attends(UUID specialistId, UUID serviceId) {
        specialistsByService.computeIfAbsent(serviceId, id -> new CopyOnWriteArrayList<>()).add(specialistId);
    }

    /** A 30 minute working slot of a specialist. */
    public void offers(UUID specialistId, Instant start) {
        slotsBySpecialist.computeIfAbsent(specialistId, id -> new CopyOnWriteArrayList<>()).add(start);
    }

    public void ownProfile(String bearerToken, UUID specialistId) {
        ownProfiles.put("Bearer " + bearerToken, specialistId);
    }

    public void withoutProfile(UUID patientId) {
        withoutProfile.add(patientId);
    }

    public void fail(Dependency dependency) {
        failing.add(dependency);
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            String path = exchange.getRequestURI().getPath();
            Dependency dependency = dependency(path);
            if (failing.contains(dependency)) {
                respond(exchange, 500, null);
            } else if (path.startsWith("/internal/")
                    && !secret(dependency).equals(exchange.getRequestHeaders().getFirst("X-Internal-Secret"))) {
                respond(exchange, 401, null);
            } else {
                answer(exchange, path, exchange.getRequestURI().getRawQuery());
            }
        }
    }

    private void answer(HttpExchange exchange, String path, String query) throws IOException {
        Matcher matcher;
        if (path.equals("/actuator/health")) {
            respond(exchange, 200, Map.of("status", "UP"));
        } else if (path.equals("/internal/v1/price")) {
            respond(exchange, 200, Map.of("amount", new java.math.BigDecimal(price)));
        } else if (path.equals("/api/auth/session")) {
            respond(exchange, 204, null);
        } else if ((matcher = SPECIALISTS_OF.matcher(path)).matches()) {
            List<UUID> found = specialistsByService.get(UUID.fromString(matcher.group(1)));
            respond(exchange, found == null ? 404 : 200,
                    found == null ? null : found.stream().map(PlatformStub::specialist).toList());
        } else if ((matcher = SERVICE.matcher(path)).matches()) {
            respond(exchange, 200, Map.of("id", matcher.group(1), "name", "Eye exam"));
        } else if ((matcher = SLOTS.matcher(path)).matches()) {
            respond(exchange, 200, Map.of("slots", slots(UUID.fromString(matcher.group(1)), query)));
        } else if (path.equals("/internal/v1/medical-professionals/specialists")) {
            respond(exchange, 200, ids(query).stream().map(PlatformStub::specialist).toList());
        } else if (path.equals("/api/v1/medical-professionals/specialists/me")) {
            UUID own = ownProfiles.get(exchange.getRequestHeaders().getFirst("Authorization"));
            respond(exchange, own == null ? 404 : 200, own == null ? null : specialist(own));
        } else if (path.equals("/internal/v1/patients/names")) {
            respond(exchange, 200, ids(query).stream().filter(id -> !withoutProfile.contains(id))
                    .map(id -> Map.of("patientId", id, "fullName", "Ana Perez")).toList());
        } else if (path.equals("/internal/v1/patients/search")) {
            respond(exchange, 200, List.of(Map.of("patientId", UUID.randomUUID(), "fullName", "Ana Perez",
                    "identificationNumber", "0102030405", "birthDate", "1990-01-01")));
        } else {
            respond(exchange, 404, null);
        }
    }

    private List<Map<String, Object>> slots(UUID specialistId, String query) {
        LocalDate from = LocalDate.parse(parameter(query, "from").get(0));
        LocalDate to = LocalDate.parse(parameter(query, "to").get(0));
        return slotsBySpecialist.getOrDefault(specialistId, List.of()).stream()
                .filter(start -> {
                    LocalDate day = LocalDate.ofInstant(start, CLINIC_ZONE);
                    return !day.isBefore(from) && !day.isAfter(to);
                })
                .sorted()
                .map(start -> Map.<String, Object>of("startAt", start.toString(),
                        "endAt", start.plusSeconds(1800).toString()))
                .toList();
    }

    private static Dependency dependency(String path) {
        if (path.startsWith("/actuator")) {
            return Dependency.PAYMENTS;
        }
        if (path.startsWith("/api/auth")) {
            return Dependency.AUTH;
        }
        if (path.contains("/medical-professionals/")) {
            return Dependency.MEDP;
        }
        return path.contains("/patients/") ? Dependency.PATIENTS : Dependency.CATALOG;
    }

    private static String secret(Dependency dependency) {
        return switch (dependency) {
            case MEDP -> MEDP_SECRET;
            case PATIENTS -> PATIENTS_SECRET;
            default -> CATALOG_SECRET;
        };
    }

    private static Map<String, Object> specialist(UUID id) {
        return Map.of("id", id, "fullName", "Dr. Vega");
    }

    private static List<UUID> ids(String query) {
        return parameter(query, "ids").stream().flatMap(value -> Arrays.stream(value.split(",")))
                .map(UUID::fromString).toList();
    }

    private static List<String> parameter(String query, String name) {
        List<String> values = new ArrayList<>();
        for (String pair : query.split("&")) {
            String[] parts = pair.split("=", 2);
            if (parts[0].equals(name)) {
                values.add(URLDecoder.decode(parts[1], StandardCharsets.UTF_8));
            }
        }
        return values;
    }

    private static void respond(HttpExchange exchange, int status, Object body) throws IOException {
        if (body == null) {
            exchange.sendResponseHeaders(status, -1);
            return;
        }
        byte[] bytes = JSON.writeValueAsBytes(body);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
