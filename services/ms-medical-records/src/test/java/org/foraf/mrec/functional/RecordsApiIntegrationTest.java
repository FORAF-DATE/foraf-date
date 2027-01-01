package org.foraf.mrec.functional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.foraf.mrec.testsupport.PlatformStub;
import org.foraf.mrec.testsupport.TestJwtKeys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.RabbitMQContainer;

/** The real service against PostgreSQL and RabbitMQ containers, with stand-ins for the services it calls. */
@SpringBootTest
@AutoConfigureMockMvc
class RecordsApiIntegrationTest {

    private static final String API = "/api/v1/records";
    private static final String SECRET = "internal-test-secret";
    private static final PlatformStub PLATFORM = new PlatformStub(SECRET);
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");
    private static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:3.13-alpine");

    static {
        POSTGRES.start();
        RABBIT.start();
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
        registry.add("mrec.auth.base-url", PLATFORM::baseUrl);
        registry.add("mrec.auth.session-cache-ttl", () -> "0s");
        registry.add("mrec.appointments.base-url", PLATFORM::baseUrl);
        registry.add("mrec.appointments.secret", () -> SECRET);
        registry.add("mrec.medp.base-url", PLATFORM::baseUrl);
        TestJwtKeys.register(registry);
    }

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private CircuitBreakerRegistry circuitBreakers;

    private final UUID patientId = UUID.randomUUID();
    private final UUID specialistId = UUID.randomUUID();
    private final String patient = TestJwtKeys.token("PATIENT", patientId);
    private final String doctor = TestJwtKeys.token("OPHTHALMOLOGIST");
    private final String otherDoctor = TestJwtKeys.token("OPHTHALMOLOGIST");
    private UUID appointmentId;

    private record Answer(int status, JsonNode body) {
    }

    @BeforeEach
    void reset() {
        PLATFORM.reset();
        PLATFORM.ownProfile(doctor, specialistId);
        PLATFORM.ownProfile(otherDoctor, UUID.randomUUID());
        appointmentId = PLATFORM.appointment(patientId, specialistId, "IN_CONSULTATION");
        circuitBreakers.getAllCircuitBreakers().forEach(CircuitBreaker::reset);
        jdbc.execute("TRUNCATE addenda, prescription_items, consultations, outbox_events");
    }

    @Test
    void aRecordIsWrittenSignedAndReadByItsPatientWithoutWhatIsPrivate() throws Exception {
        Answer draft = save(appointmentId, doctor, null, "Blurred vision", "Myopia");
        assertEquals(200, draft.status());
        assertEquals(0, call(HttpMethod.GET, "/me", patient, null).body().size(), "a draft is not shown");

        String id = draft.body().path("id").asText();
        Answer signed = sign(id, doctor, 0);
        assertEquals(200, signed.status());
        addNote(id, "Only for the clinic", false);
        addNote(id, "Come back in a month", true);

        JsonNode mine = call(HttpMethod.GET, "/me/" + id, patient, null).body();
        assertEquals("Myopia", mine.path("diagnosis").asText());
        assertEquals("Timolol", mine.path("prescription").path(0).path("medication").asText());
        assertEquals("Dr. Test", mine.path("specialistName").asText());
        assertTrue(mine.path("privateObservations").isMissingNode());
        assertEquals(1, mine.path("addenda").size());
        awaitPublished(3);
    }

    @Test
    void aSignedRecordCannotBeChangedNotEvenInTheDatabase() throws Exception {
        String id = save(appointmentId, doctor, null, "Reason", "Diagnosis").body().path("id").asText();
        sign(id, doctor, 0);

        assertEquals(409, save(appointmentId, doctor, 1L, "Other", "Other").status());
        assertThrows(DataAccessException.class,
                () -> jdbc.update("UPDATE consultations SET diagnosis = 'changed'"));
        assertThrows(DataAccessException.class, () -> jdbc.update("DELETE FROM prescription_items"));
    }

    @Test
    void anotherOphthalmologistAndOtherRolesAreRefused() throws Exception {
        String id = save(appointmentId, doctor, null, "Reason", "Diagnosis").body().path("id").asText();

        assertEquals(403, save(appointmentId, otherDoctor, 0L, "x", "y").status());
        assertEquals(403, sign(id, otherDoctor, 0).status());
        assertEquals(403, call(HttpMethod.GET, "/patients/" + patientId + "/history", otherDoctor, null).status());
        assertEquals(403, call(HttpMethod.GET, "/me", doctor, null).status());
        assertEquals(403, call(HttpMethod.GET, "/patients/" + patientId + "/history", patient, null).status());
        assertEquals(403, call(HttpMethod.GET, "/me", TestJwtKeys.token("ADMINISTRATOR"), null).status());
        assertEquals(401, call(HttpMethod.GET, "/me", null, null).status());
        sign(id, doctor, 0);
        assertEquals(404, call(HttpMethod.GET, "/me/" + id, TestJwtKeys.token("PATIENT"), null).status());
    }

    @Test
    void theHistoryShowsADraftOnlyToItsAuthor() throws Exception {
        UUID otherSpecialist = UUID.randomUUID();
        String colleague = TestJwtKeys.token("OPHTHALMOLOGIST");
        PLATFORM.ownProfile(colleague, otherSpecialist);
        PLATFORM.appointment(patientId, otherSpecialist, "CONFIRMED");
        save(appointmentId, doctor, null, "Reason", "Diagnosis");

        Answer seenByColleague = call(HttpMethod.GET, "/patients/" + patientId + "/history", colleague, null);
        assertEquals(200, seenByColleague.status());
        assertEquals(2, seenByColleague.body().size());
        seenByColleague.body().forEach(entry -> assertTrue(entry.path("record").isNull()));
        Answer own = call(HttpMethod.GET, "/consultations/by-appointment/" + appointmentId, doctor, null);
        assertEquals("Diagnosis", own.body().path("record").path("content").path("diagnosis").asText());
    }

    @Test
    void itRefusesWhatCannotBeRecordedYetOrIsOutOfDate() throws Exception {
        UUID notStarted = PLATFORM.appointment(patientId, specialistId, "CONFIRMED");
        assertEquals(409, save(notStarted, doctor, null, "Reason", "Diagnosis").status());
        UUID finished = PLATFORM.appointment(patientId, specialistId, "COMPLETED");
        assertEquals(409, save(finished, doctor, null, "Reason", "Diagnosis").status());
        assertEquals(404, save(UUID.randomUUID(), doctor, null, "Reason", "Diagnosis").status());

        String id = save(appointmentId, doctor, null, "Reason", "").body().path("id").asText();
        assertEquals(409, save(appointmentId, doctor, null, "Second screen", "x").status());
        assertEquals(409, sign(id, doctor, 0).status(), "no diagnosis");
        assertEquals(400, call(HttpMethod.PUT, "/consultations/by-appointment/" + appointmentId, doctor,
                Map.of("version", 0, "reason", "r", "diagnosis", "d", "instructions", "", "privateObservations", "",
                        "prescription", List.of(Map.of("medication", "x", "dose", "", "frequency", "",
                                "duration", "")))).status());
    }

    @Test
    void nothingIsWrittenWhileAppointmentsDoesNotAnswer() throws Exception {
        PLATFORM.takeAppointmentsDown();

        assertEquals(503, save(appointmentId, doctor, null, "Reason", "Diagnosis").status());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM consultations", Integer.class));
    }

    @Test
    void publishesItsApiDescription() throws Exception {
        var response = mockMvc.perform(MockMvcRequestBuilders.get("/v3/api-docs")).andReturn().getResponse();

        assertEquals(200, response.getStatus());
        assertTrue(response.getContentAsString().contains("/api/v1/records/me"));
    }

    private void addNote(String id, String note, boolean visible) throws Exception {
        assertEquals(200, call(HttpMethod.POST, "/consultations/" + id + "/addenda", doctor,
                Map.of("note", note, "visibleToPatient", visible)).status());
    }

    private Answer save(UUID appointment, String token, Long version, String reason, String diagnosis)
            throws Exception {
        String body = "{\"version\":" + version + ",\"reason\":\"" + reason + "\",\"diagnosis\":\"" + diagnosis
                + "\",\"instructions\":\"Rest\",\"privateObservations\":\"private\",\"prescription\":[{"
                + "\"medication\":\"Timolol\",\"dose\":\"1 drop\",\"frequency\":\"12 h\",\"duration\":\"\"}]}";
        return call(HttpMethod.PUT, "/consultations/by-appointment/" + appointment, token, body);
    }

    private Answer sign(String id, String token, long version) throws Exception {
        return call(HttpMethod.POST, "/consultations/" + id + "/sign", token, Map.of("version", version));
    }

    private Answer call(HttpMethod method, String path, String token, Object body) throws Exception {
        var request = MockMvcRequestBuilders.request(method, API + path);
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON)
                    .content(body instanceof String text ? text : objectMapper.writeValueAsString(body));
        }
        var response = mockMvc.perform(request).andReturn().getResponse();
        String content = response.getContentAsString();
        return new Answer(response.getStatus(), content.isEmpty() ? null : objectMapper.readTree(content));
    }

    private void awaitPublished(int expected) throws InterruptedException {
        long end = System.nanoTime() + Duration.ofSeconds(20).toNanos();
        Integer published = 0;
        while (System.nanoTime() < end && published < expected) {
            Thread.sleep(200);
            published = jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE published_at IS NOT NULL",
                    Integer.class);
        }
        assertEquals(expected, published);
    }
}
