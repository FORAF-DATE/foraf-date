package org.foraf.cord.functional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.foraf.cord.testsupport.InMemoryStorage;
import org.foraf.cord.testsupport.PlatformStub;
import org.foraf.cord.testsupport.TestJwtKeys;
import org.foraf.cord.usecase.TrackPatientChoice;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.RabbitMQContainer;

/** The real service against PostgreSQL and RabbitMQ, with stand-ins for storage and the services it calls. */
@SpringBootTest(properties = "spring.kafka.listener.auto-startup=false")
@AutoConfigureMockMvc
@Import(OrdersApiIntegrationTest.Storage.class)
class OrdersApiIntegrationTest {

    private static final String API = "/api/v1/orders";
    private static final String SECRET = "internal-test-secret";
    private static final byte[] PDF = "%PDF-1.7 result".getBytes();
    private static final PlatformStub PLATFORM = new PlatformStub(SECRET);
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");
    private static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:3.13-alpine");

    static {
        POSTGRES.start();
        RABBIT.start();
    }

    @TestConfiguration
    static class Storage {

        @Bean
        @Primary
        InMemoryStorage inMemoryStorage() {
            return new InMemoryStorage();
        }
    }

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.rabbitmq.host", RABBIT::getHost);
        registry.add("spring.rabbitmq.port", RABBIT::getAmqpPort);
        registry.add("spring.rabbitmq.username", RABBIT::getAdminUsername);
        registry.add("spring.rabbitmq.password", RABBIT::getAdminPassword);
        registry.add("cord.auth.base-url", PLATFORM::baseUrl);
        registry.add("cord.auth.session-cache-ttl", () -> "0s");
        registry.add("cord.appointments.base-url", PLATFORM::baseUrl);
        registry.add("cord.appointments.secret", () -> SECRET);
        registry.add("cord.patients.base-url", PLATFORM::baseUrl);
        registry.add("cord.patients.secret", () -> SECRET);
        registry.add("cord.medp.base-url", PLATFORM::baseUrl);
        TestJwtKeys.register(registry);
    }

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private InMemoryStorage storage;
    @Autowired
    private TrackPatientChoice choices;

    private final UUID patientId = UUID.randomUUID();
    private final UUID specialistId = UUID.randomUUID();
    private final UUID otherSpecialistId = UUID.randomUUID();
    private final String patient = TestJwtKeys.token("PATIENT", patientId);
    private final String otherPatient = TestJwtKeys.token("PATIENT", UUID.randomUUID());
    private final String doctor = TestJwtKeys.token("OPHTHALMOLOGIST");
    private final String otherDoctor = TestJwtKeys.token("OPHTHALMOLOGIST");
    private UUID appointmentId;

    private record Answer(int status, JsonNode body) {
    }

    @BeforeEach
    void reset() {
        PLATFORM.reset();
        PLATFORM.ownProfile(doctor, specialistId);
        PLATFORM.ownProfile(otherDoctor, otherSpecialistId);
        appointmentId = PLATFORM.appointment(patientId, specialistId, "IN_CONSULTATION");
    }

    @Test
    void anOrderGoesFromIssuedToReviewed() throws Exception {
        JsonNode order = issue("key-1").body();
        String id = order.get("id").asText();
        assertEquals("ISSUED", order.get("status").asText());
        assertEquals(id, issue("key-1").body().get("id").asText());

        String fileId = upload(id, PDF, PDF);
        JsonNode uploaded = call(HttpMethod.POST, "/" + id + "/files/" + fileId + "/confirm", patient, null).body();
        assertEquals("UPLOADED", uploaded.get("status").asText());
        assertEquals(1, call(HttpMethod.GET, "/pending-review", doctor, null).body().size());

        Answer stale = call(HttpMethod.PATCH, "/" + id + "/review", doctor, Map.of("version", 0));
        assertEquals(409, stale.status());
        JsonNode reviewed = call(HttpMethod.PATCH, "/" + id + "/review", doctor,
                Map.of("version", uploaded.get("version").asLong())).body();
        assertEquals("REVIEWED", reviewed.get("status").asText());
        assertEquals(409, call(HttpMethod.DELETE, "/" + id + "/files/" + fileId, patient, null).status());
        assertTrue(jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE payload->>'orderId' = ?",
                Integer.class, id) >= 3);
    }

    @Test
    void aReturnedResultIsSentAgain() throws Exception {
        String id = issue("key-2").body().get("id").asText();
        String fileId = upload(id, PDF, PDF);
        JsonNode uploaded = call(HttpMethod.POST, "/" + id + "/files/" + fileId + "/confirm", patient, null).body();

        JsonNode returned = call(HttpMethod.PATCH, "/" + id + "/return", doctor,
                Map.of("reason", "Blurred", "version", uploaded.get("version").asLong())).body();
        assertEquals("RETURNED", returned.get("status").asText());
        assertEquals(204, call(HttpMethod.DELETE, "/" + id + "/files/" + fileId, patient, null).status());
        assertEquals(409, call(HttpMethod.PATCH, "/" + id + "/cancel", doctor, Map.of("reason", "x")).status());
    }

    @Test
    void aFileThatIsNotWhatItSaysIsRefused() throws Exception {
        String id = issue("key-3").body().get("id").asText();
        byte[] renamed = "MZ not a document".substring(0, PDF.length).getBytes();
        String fileId = upload(id, PDF, renamed);

        assertEquals(409, call(HttpMethod.POST, "/" + id + "/files/" + fileId + "/confirm", patient, null).status());
        assertEquals("ISSUED", call(HttpMethod.GET, "/" + id, patient, null).body().get("status").asText());
    }

    @Test
    void onlyThePatientAndWhoAttendsThemReachTheOrder() throws Exception {
        JsonNode order = issue("key-4").body();
        String id = order.get("id").asText();

        assertEquals(404, call(HttpMethod.GET, "/" + id, otherPatient, null).status());
        assertEquals(403, call(HttpMethod.GET, "/" + id, otherDoctor, null).status());
        assertEquals(403, send(MockMvcRequestBuilders.post(API).header("Idempotency-Key", "x"), patient, body())
                .status());
        assertEquals(401, mockMvc.perform(MockMvcRequestBuilders.get(API + "/me")).andReturn().getResponse()
                .getStatus());
        JsonNode check = objectMapper.readTree(mockMvc.perform(MockMvcRequestBuilders
                .get(API + "/verify/" + order.get("verificationCode").asText())).andReturn().getResponse()
                .getContentAsString());
        assertEquals("A.T.", check.get("patientInitials").asText());
    }

    @Test
    void theChosenOphthalmologistSeesThePendingResult() throws Exception {
        String id = issue("key-5").body().get("id").asText();
        String fileId = upload(id, PDF, PDF);
        call(HttpMethod.POST, "/" + id + "/files/" + fileId + "/confirm", patient, null);
        assertEquals(0, call(HttpMethod.GET, "/pending-review", otherDoctor, null).body().size());

        UUID next = PLATFORM.appointment(patientId, otherSpecialistId, "CONFIRMED");
        choices.on(next, patientId, otherSpecialistId, Instant.now(), true, Instant.now());
        assertEquals(1, call(HttpMethod.GET, "/pending-review", otherDoctor, null).body().size());
        assertEquals(200, call(HttpMethod.GET, "/" + id, otherDoctor, null).status());

        choices.on(next, patientId, otherSpecialistId, Instant.now(), false, Instant.now());
        assertEquals(0, call(HttpMethod.GET, "/pending-review", otherDoctor, null).body().size());
    }

    @Test
    void theOrderIsIssuedOnlyInConsultationAndDownloadsAsPdf() throws Exception {
        UUID finished = PLATFORM.appointment(patientId, specialistId, "COMPLETED");
        assertEquals(409, send(MockMvcRequestBuilders.post(API).header("Idempotency-Key", "late"), doctor,
                Map.of("appointmentId", finished, "type", "REFERRAL", "description", "x")).status());

        String id = issue("key-6").body().get("id").asText();
        var pdf = mockMvc.perform(MockMvcRequestBuilders.get(API + "/" + id + "/pdf")
                .header("Authorization", "Bearer " + patient)).andReturn().getResponse();
        assertEquals(200, pdf.getStatus());
        assertEquals("%PDF", new String(pdf.getContentAsByteArray(), 0, 4));

        PLATFORM.takeAppointmentsDown();
        assertEquals(200, call(HttpMethod.GET, "/me", patient, null).status());
        assertEquals(503, call(HttpMethod.GET, "/patients/" + patientId, doctor, null).status());
    }

    private Map<String, Object> body() {
        return Map.of("appointmentId", appointmentId, "type", "EXAM", "examCode", "MACULA_OCT",
                "description", "Check the macula");
    }

    private Answer issue(String key) throws Exception {
        return send(MockMvcRequestBuilders.post(API).header("Idempotency-Key", key), doctor, body());
    }

    /** Announces a file of the declared content and sends the other one to the link. */
    private String upload(String orderId, byte[] declared, byte[] sent) throws Exception {
        JsonNode link = call(HttpMethod.POST, "/" + orderId + "/files", patient,
                Map.of("fileName", "r.pdf", "contentType", "application/pdf", "sizeBytes", declared.length)).body();
        storage.put(URI.create(link.get("uploadUrl").asText()), sent);
        return link.get("fileId").asText();
    }

    private Answer call(HttpMethod method, String path, String token, Object body) throws Exception {
        return send(MockMvcRequestBuilders.request(method, API + path), token, body);
    }

    private Answer send(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
                        String token, Object body) throws Exception {
        request.header("Authorization", "Bearer " + token);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body));
        }
        var response = mockMvc.perform(request).andReturn().getResponse();
        String text = response.getContentAsString();
        return new Answer(response.getStatus(), text.isBlank() ? null : objectMapper.readTree(text));
    }
}
