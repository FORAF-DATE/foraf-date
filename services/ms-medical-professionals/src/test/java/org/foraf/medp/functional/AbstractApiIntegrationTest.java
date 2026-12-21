package org.foraf.medp.functional;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.util.UUID;
import java.nio.charset.StandardCharsets;
import org.springframework.amqp.core.MessageBuilder;
import org.foraf.medp.testsupport.CatalogStub;
import org.foraf.medp.testsupport.AuthStub;
import org.foraf.medp.testsupport.TestJwtKeys;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.RabbitMQContainer;

/**
 * Starts the real service against isolated PostgreSQL, Redis, and RabbitMQ containers (shared by every functional
 * test class), a stand-in for MS-Service-Catalog, and offers helpers to call the API with signed JWTs and to observe cache keys and published events.
 */
@SpringBootTest(properties = "server.port=0")
@AutoConfigureMockMvc
abstract class AbstractApiIntegrationTest {

    static final String SPECIALISTS = "/api/v1/medical-professionals/specialists";

    static final CatalogStub CATALOG = new CatalogStub();
    static final CatalogGrpcStub CATALOG_GRPC = new CatalogGrpcStub();

    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");
    private static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);
    private static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:3.13-alpine");

    static {
        POSTGRES.start();
        REDIS.start();
        RABBIT.start();
    }

    @DynamicPropertySource
    static void configureInfrastructure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        registry.add("spring.rabbitmq.host", RABBIT::getHost);
        registry.add("spring.rabbitmq.port", RABBIT::getAmqpPort);
        registry.add("spring.rabbitmq.username", RABBIT::getAdminUsername);
        registry.add("spring.rabbitmq.password", RABBIT::getAdminPassword);
        registry.add("medp.service-catalog.base-url", CATALOG::baseUrl);
        registry.add("medp.service-catalog.grpc-address", CATALOG_GRPC::address);
        TestJwtKeys.register(registry);
    }

    /** A published event: its routing key and JSON payload. */
    record Event(String routingKey, JsonNode body) {
    }

    @Autowired
    protected MockMvc mockMvc;
    @Autowired
    protected ObjectMapper objectMapper;
    @Autowired
    protected JdbcTemplate jdbc;
    @Autowired
    protected StringRedisTemplate redis;
    @Autowired
    private AmqpAdmin amqpAdmin;
    @Autowired
    private RabbitTemplate rabbitTemplate;
    @Autowired
    private TopicExchange medpEventsExchange;
    @Autowired
    private CircuitBreakerRegistry circuitBreakers;

    protected final String adminToken = TestJwtKeys.token(UUID.randomUUID(), "ADMIN");
    protected final String patientToken = TestJwtKeys.token(UUID.randomUUID(), "PATIENT");

    @BeforeEach
    void resetCatalog() {
        AuthStub.INSTANCE.reset();
        CATALOG.reset();
        CATALOG_GRPC.reset();
        circuitBreakers.circuitBreaker("serviceCatalogGrpc").reset();
        circuitBreakers.circuitBreaker("serviceCatalog").reset();
    }

    // --- requests

    protected ResultActions call(HttpMethod method, String path, String token, String body) throws Exception {
        MockHttpServletRequestBuilder request = MockMvcRequestBuilders.request(method, path);
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mockMvc.perform(request);
    }

    protected JsonNode read(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString());
    }

    // --- fixtures

    protected UUID createSpecialty() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO specialties (id, name) VALUES (?, ?)", id, "Specialty " + id);
        return id;
    }

    protected static String uniqueLicense() {
        return "LIC-" + UUID.randomUUID().toString().substring(0, 12).toUpperCase();
    }

    protected static String specialistBody(UUID authUserId, String license, UUID... specialtyIds) {
        StringBuilder ids = new StringBuilder();
        for (UUID id : specialtyIds) {
            ids.append(ids.length() == 0 ? "" : ",").append('"').append(id).append('"');
        }
        return """
                {"authUserId":"%s","fullName":"Valeria Mendoza","professionalLicenseNumber":"%s",
                 "contactEmail":"vmendoza@foraf.org","specialtyIds":[%s]}
                """.formatted(authUserId, license, ids);
    }

    /** Registers an active specialist as an admin and returns the created profile. */
    protected JsonNode createSpecialist(UUID authUserId) throws Exception {
        return read(call(HttpMethod.POST, SPECIALISTS, adminToken,
                specialistBody(authUserId, uniqueLicense(), createSpecialty())));
    }

    protected static String ownerToken(UUID authUserId) {
        return TestJwtKeys.token(authUserId, "OPHTHALMOLOGIST");
    }

    // --- redis

    protected void putSlotsCacheKey(String specialistId, String suffix) {
        redis.opsForValue().set("medp:slots:" + specialistId + ":" + suffix, "cached");
    }

    protected boolean slotsCacheKeyExists(String specialistId, String suffix) {
        return Boolean.TRUE.equals(redis.hasKey("medp:slots:" + specialistId + ":" + suffix));
    }

    // --- rabbitmq

    /** Declares a throwaway queue bound to every {@code medp.*} event and returns its name. */
    protected String listenToEvents() {
        awaitEmptyOutbox();
        // Exclusive queues disappear with the connection; autoDelete would drop the queue after the first receive.
        Queue queue = new Queue("test-" + UUID.randomUUID(), false, true, false);
        amqpAdmin.declareQueue(queue);
        amqpAdmin.declareBinding(BindingBuilder.bind(queue).to(medpEventsExchange).with("medp.#"));
        return queue.getName();
    }

    /** Events are published in the background; this keeps those of the test setup out of a new queue. */
    private void awaitEmptyOutbox() {
        long deadline = System.currentTimeMillis() + 10_000;
        while (jdbc.queryForObject("SELECT count(*) FROM event_outbox WHERE published_at IS NULL", Long.class) > 0) {
            if (System.currentTimeMillis() > deadline) {
                throw new IllegalStateException("The outbox did not drain");
            }
            java.util.concurrent.locks.LockSupport.parkNanos(50_000_000);
        }
    }

    /** Publishes a service event the way MS-ServiceCatalog does, including the class name its converter records. */
    protected void publishCatalogEvent(String routingKey, UUID serviceId) {
        Message message = MessageBuilder
                .withBody("""
                        {"eventId":"%s","eventType":"%s","service":{"id":"%s","durationMinutes":60,"active":true}}
                        """.formatted(UUID.randomUUID(), routingKey, serviceId).getBytes(StandardCharsets.UTF_8))
                .setContentType("application/json")
                .setHeader("__TypeId__", "org.foraf.srvc.OutboxCatalogEventPublisher$ServiceEventMessage")
                .build();
        rabbitTemplate.send("ophthalmology.catalog.events", routingKey, message);
    }

    protected Event nextEvent(String queue) throws Exception {
        Message message = rabbitTemplate.receive(queue, 5000);
        if (message == null) {
            return null;
        }
        return new Event(message.getMessageProperties().getReceivedRoutingKey(),
                objectMapper.readTree(message.getBody()));
    }

    protected boolean noEventArrives(String queue) {
        return rabbitTemplate.receive(queue, 700) == null;
    }
}
