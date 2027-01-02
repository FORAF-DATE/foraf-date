package org.foraf.appt.functional;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.UUID;
import org.foraf.appt.testsupport.PlatformStub;
import org.foraf.appt.testsupport.TestJwtKeys;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.kafka.KafkaContainer;

/**
 * Starts the real service against isolated PostgreSQL, Kafka and RabbitMQ containers, shared by every functional test class,
 * and a stand-in for the services it calls.
 */
@SpringBootTest
@AutoConfigureMockMvc
abstract class AbstractApiIntegrationTest {

    static final String API = "/api/v1/appointments";

    static final String INTERNAL_SECRET = "internal-test-secret";

    static final PlatformStub PLATFORM = new PlatformStub();
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:3.9.1");

    private static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:3.13-alpine");

    static {
        POSTGRES.start();
        KAFKA.start();
        RABBIT.start();
    }

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        registry.add("spring.rabbitmq.host", RABBIT::getHost);
        registry.add("spring.rabbitmq.port", RABBIT::getAmqpPort);
        registry.add("spring.rabbitmq.username", RABBIT::getAdminUsername);
        registry.add("spring.rabbitmq.password", RABBIT::getAdminPassword);
        registry.add("appt.auth.base-url", PLATFORM::baseUrl);
        registry.add("appt.payments.base-url", PLATFORM::baseUrl);
        registry.add("appt.auth.session-cache-ttl", () -> "0s");
        registry.add("appt.catalog.base-url", PLATFORM::baseUrl);
        registry.add("appt.catalog.secret", () -> PlatformStub.CATALOG_SECRET);
        registry.add("appt.medp.base-url", PLATFORM::baseUrl);
        registry.add("appt.medp.secret", () -> PlatformStub.MEDP_SECRET);
        registry.add("appt.patients.base-url", PLATFORM::baseUrl);
        registry.add("appt.patients.secret", () -> PlatformStub.PATIENTS_SECRET);
        registry.add("appt.internal.shared-secret", () -> INTERNAL_SECRET);
        TestJwtKeys.register(registry);
    }

    /** An answer of the API: its status and JSON body, which is null when there is none. */
    record Answer(int status, JsonNode body) {

        String text(String field) {
            return body.path(field).asText();
        }

        UUID id() {
            return UUID.fromString(text("id"));
        }
    }

    @Autowired
    protected MockMvc mockMvc;
    @Autowired
    protected ObjectMapper objectMapper;
    @Autowired
    protected JdbcTemplate jdbc;
    @Autowired
    private CircuitBreakerRegistry circuitBreakers;

    protected final UUID patientId = UUID.randomUUID();
    protected final String patient = TestJwtKeys.token("PATIENT", patientId);
    protected final String receptionist = TestJwtKeys.token("RECEPTIONIST");
    protected final String administrator = TestJwtKeys.token("ADMINISTRATOR");
    protected final String ophthalmologist = TestJwtKeys.token("OPHTHALMOLOGIST");

    protected final UUID specialistId = UUID.randomUUID();
    protected final UUID serviceId = UUID.randomUUID();

    @BeforeEach
    void resetSharedState() {
        PLATFORM.reset();
        PLATFORM.attends(specialistId, serviceId);
        PLATFORM.ownProfile(ophthalmologist, specialistId);
        circuitBreakers.getAllCircuitBreakers().forEach(CircuitBreaker::reset);
        jdbc.execute("TRUNCATE appointment_history, appointments, outbox_events, processed_events");
        jdbc.update("""
                UPDATE appointment_settings SET hold_minutes = 3, min_notice_minutes = 120, booking_horizon_days = 60,
                    change_deadline_hours = 24, max_reschedules = 2, check_in_opens_minutes = 30,
                    check_in_closes_minutes = 15
                """);
    }

    /** Offers a slot of the specialist that starts after the given time from now. */
    protected Instant slotIn(Duration ahead) {
        Instant start = Instant.now().plus(ahead).truncatedTo(ChronoUnit.SECONDS);
        PLATFORM.offers(specialistId, start);
        return start;
    }

    protected static LocalDate clinicDate(Instant instant) {
        return LocalDate.ofInstant(instant, PlatformStub.CLINIC_ZONE);
    }

    protected MockHttpServletRequestBuilder request(HttpMethod method, String path, String token) {
        MockHttpServletRequestBuilder request = MockMvcRequestBuilders.request(method, path);
        return token == null ? request : request.header("Authorization", "Bearer " + token);
    }

    protected Answer call(MockHttpServletRequestBuilder request) throws Exception {
        var response = mockMvc.perform(request).andReturn().getResponse();
        String content = response.getContentAsString();
        return new Answer(response.getStatus(), content.isEmpty() ? null : objectMapper.readTree(content));
    }

    protected Answer get(String path, String token) throws Exception {
        return call(request(HttpMethod.GET, API + path, token));
    }

    protected Answer send(HttpMethod method, String path, String token, Object body) throws Exception {
        MockHttpServletRequestBuilder request = request(method, API + path, token);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body));
        }
        return call(request);
    }

    protected Answer post(String path, String token, Object body) throws Exception {
        return send(HttpMethod.POST, path, token, body);
    }

    protected MockHttpServletRequestBuilder holdRequest(String token, UUID forPatient, Instant start, String key) {
        String patientField = forPatient == null ? "" : "\"patientId\":\"" + forPatient + "\",";
        return request(HttpMethod.POST, API + "/holds", token)
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{" + patientField + "\"specialistId\":\"" + specialistId + "\",\"serviceId\":\""
                        + serviceId + "\",\"startAt\":\"" + start + "\"}");
    }

    protected Answer hold(String token, UUID forPatient, Instant start) throws Exception {
        return call(holdRequest(token, forPatient, start, UUID.randomUUID().toString()));
    }

    /** A confirmed appointment of the test patient, booked by reception so that no notice is needed. */
    protected UUID confirmed(Instant start) throws Exception {
        UUID id = hold(receptionist, patientId, start).id();
        assertEquals(200, post("/" + id + "/confirm", receptionist, null).status());
        return id;
    }

    protected String statusOf(UUID appointmentId) {
        return jdbc.queryForObject("SELECT status FROM appointments WHERE id = ?", String.class, appointmentId);
    }
}
