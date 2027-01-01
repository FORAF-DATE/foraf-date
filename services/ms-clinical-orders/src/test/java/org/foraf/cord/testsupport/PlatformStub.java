package org.foraf.cord.testsupport;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Stands in for MS-Auth, MS-Patients, MS-Appointments and MS-MedicalProfessionals. */
public final class PlatformStub {

    private record Appointment(UUID id, UUID patientId, UUID specialistId, String status) {

        String json() {
            return "{\"appointmentId\":\"" + id + "\",\"patientId\":\"" + patientId + "\",\"specialistId\":\""
                    + specialistId + "\",\"serviceName\":\"Eye exam\",\"specialistName\":\"Dr. Test\",\"startAt\":\""
                    + Instant.parse("2026-12-01T15:00:00Z") + "\",\"status\":\"" + status + "\"}";
        }
    }

    private final HttpServer server;
    private final Map<UUID, Appointment> appointments = new ConcurrentHashMap<>();
    private final Map<String, UUID> profiles = new ConcurrentHashMap<>();
    private volatile boolean appointmentsDown;

    public PlatformStub(String internalSecret) {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException failure) {
            throw new IllegalStateException(failure);
        }
        server.createContext("/api/auth/session", exchange -> answer(exchange, 200, "{}"));
        server.createContext("/api/v1/medical-professionals/specialists/me", exchange -> {
            String token = exchange.getRequestHeaders().getFirst("Authorization").substring("Bearer ".length());
            UUID specialist = profiles.get(token);
            answer(exchange, specialist == null ? 404 : 200, "{\"id\":\"" + specialist + "\"}");
        });
        server.createContext("/internal/v1/patients/names", exchange -> {
            String id = exchange.getRequestURI().getQuery().substring("ids=".length());
            answer(exchange, 200, "[{\"patientId\":\"" + id + "\",\"fullName\":\"Ana Torres\"}]");
        });
        server.createContext("/internal/v1/appointments", exchange -> {
            if (appointmentsDown) {
                answer(exchange, 500, "{}");
                return;
            }
            if (!internalSecret.equals(exchange.getRequestHeaders().getFirst("X-Internal-Secret"))) {
                answer(exchange, 401, "{}");
                return;
            }
            String path = exchange.getRequestURI().getPath();
            if (path.endsWith("/clinical-history")) {
                UUID patient = UUID.fromString(exchange.getRequestURI().getQuery().substring("patientId=".length()));
                List<String> found = new ArrayList<>();
                appointments.values().stream().filter(appointment -> appointment.patientId().equals(patient))
                        .forEach(appointment -> found.add(appointment.json()));
                answer(exchange, 200, "[" + String.join(",", found) + "]");
                return;
            }
            Appointment appointment = appointments.get(UUID.fromString(path.split("/")[4]));
            answer(exchange, appointment == null ? 404 : 200, appointment == null ? "{}" : appointment.json());
        });
        server.start();
    }

    public String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    public void reset() {
        appointments.clear();
        profiles.clear();
        appointmentsDown = false;
    }

    public void ownProfile(String token, UUID specialistId) {
        profiles.put(token, specialistId);
    }

    public UUID appointment(UUID patientId, UUID specialistId, String status) {
        UUID id = UUID.randomUUID();
        appointments.put(id, new Appointment(id, patientId, specialistId, status));
        return id;
    }

    public void takeAppointmentsDown() {
        appointmentsDown = true;
    }

    private static void answer(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
