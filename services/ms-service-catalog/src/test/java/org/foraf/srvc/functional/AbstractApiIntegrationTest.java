package org.foraf.srvc.functional;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.math.BigDecimal;
import java.io.IOException;
import java.net.ServerSocket;
import java.util.Collection;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import org.foraf.srvc.testsupport.AuthStub;
import org.foraf.srvc.testsupport.MedpStub;
import org.foraf.srvc.testsupport.TestJwtKeys;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.RedisCallback;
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
 * test class), a stand-in for MS-Medical-Professionals, and a real gRPC server on a free port. It offers helpers
 * to call the API with signed JWTs and to observe cache keys and published events.
 */
@SpringBootTest(properties = "server.port=0")
@AutoConfigureMockMvc
abstract class AbstractApiIntegrationTest {

    static final UUID GENERAL = UUID.fromString("3f6c2a10-7b1e-4c55-9d2a-0a1b2c3d4e01");
    static final UUID RETINA = UUID.fromString("3f6c2a10-7b1e-4c55-9d2a-0a1b2c3d4e02");
    static final UUID GLAUCOMA = UUID.fromString("3f6c2a10-7b1e-4c55-9d2a-0a1b2c3d4e03");
    static final UUID CORNEA = UUID.fromString("3f6c2a10-7b1e-4c55-9d2a-0a1b2c3d4e04");

    static final String SERVICES = "/api/v1/services";
    static final String CATALOG_EVENTS_QUEUE = "test.catalog.events";
    static final String MEDP_EXCHANGE = "medp.events";
    static final String STATUS_CHANGED = "medp.specialist.status.changed";
    static final String SPECIALTIES_CHANGED = "medp.specialist.specialties.changed";

    static final MedpStub MEDP = new MedpStub();
    static final int GRPC_PORT = freePort();

    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");
    private static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);
    private static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:3.13-alpine");

    static {
        POSTGRES.start();
        REDIS.start();
        RABBIT.start();
    }

    static final String INTERNAL_SECRET = "srvc-internal-test-secret";

    @DynamicPropertySource
    static void configureInfrastructure(DynamicPropertyRegistry registry) {
        registry.add("srvc.internal.shared-secret", () -> INTERNAL_SECRET);
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        registry.add("spring.rabbitmq.host", RABBIT::getHost);
        registry.add("spring.rabbitmq.port", RABBIT::getAmqpPort);
        registry.add("spring.rabbitmq.username", RABBIT::getAdminUsername);
        registry.add("spring.rabbitmq.password", RABBIT::getAdminPassword);
        registry.add("srvc.medp.base-url", MEDP::baseUrl);
        registry.add("spring.grpc.server.port", () -> GRPC_PORT);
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
    private TopicExchange catalogEventsExchange;
    @Autowired
    private CircuitBreakerRegistry circuitBreakers;

    protected final String adminToken = TestJwtKeys.token("ADMINISTRATOR");
    protected final String receptionistToken = TestJwtKeys.token("RECEPTIONIST");
    protected final String patientToken = TestJwtKeys.token("PATIENT");
    protected final String ophthalmologistToken = TestJwtKeys.token("OPHTHALMOLOGIST");
    protected final String internalToken = TestJwtKeys.token("INTERNAL_SERVICE");

    @BeforeEach
    void resetSharedState() {
        MEDP.reset();
        AuthStub.INSTANCE.reset();
        circuitBreakers.circuitBreaker("specialistClient").reset();
        redis.execute((RedisCallback<Object>) connection -> {
            connection.serverCommands().flushAll();
            return null;
        });
        amqpAdmin.declareQueue(new Queue(CATALOG_EVENTS_QUEUE, false, false, false));
        amqpAdmin.declareBinding(BindingBuilder.bind(new Queue(CATALOG_EVENTS_QUEUE, false, false, false))
                .to(catalogEventsExchange).with("catalog.service.#"));
        awaitEmptyOutbox();
        amqpAdmin.purgeQueue(CATALOG_EVENTS_QUEUE, true);
    }

    /** Events are published in the background; those of an earlier test must be out before the queue is purged. */
    private void awaitEmptyOutbox() {
        long deadline = System.currentTimeMillis() + 10_000;
        while (jdbc.queryForObject("SELECT count(*) FROM event_outbox WHERE published_at IS NULL", Long.class) > 0) {
            if (System.currentTimeMillis() > deadline) {
                throw new IllegalStateException("The outbox did not drain");
            }
            java.util.concurrent.locks.LockSupport.parkNanos(50_000_000);
        }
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

    protected int statusOf(ResultActions result) {
        return result.andReturn().getResponse().getStatus();
    }

    // --- fixtures

    protected static String uniqueCode() {
        return "FT-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    /** Inserts an active service as the seed migration would, and returns the fields the tests read from it. */
    protected JsonNode createService(UUID specialtyId, Collection<UUID> compatible) throws Exception {
        UUID id = UUID.randomUUID();
        String code = uniqueCode();
        String name = "Service " + id;
        jdbc.update("""
                INSERT INTO ophthalmic_services (id, specialty_id, code, name, description, duration_minutes,
                    requires_preparation, active, created_by, created_at, updated_at)
                VALUES (?, ?, ?, ?, 'Functional test service', 30, false, true, 'functional-test', now(), now())
                """, id, specialtyId, code, name);
        if (compatible != null) {
            for (UUID other : compatible) {
                if (!other.equals(specialtyId)) {
                    jdbc.update("INSERT INTO service_compatible_specialties (service_id, specialty_id) VALUES (?, ?)", id, other);
                }
            }
        }
        ObjectNode service = objectMapper.createObjectNode();
        service.put("id", id.toString());
        service.put("code", code);
        service.put("name", name);
        return service;
    }

    /** The standard price every service currently shows. */
    protected BigDecimal standardPrice() {
        return jdbc.queryForObject("SELECT price FROM catalog_standard_price WHERE id = 1", BigDecimal.class);
    }

    protected void setServiceActive(String serviceId, boolean active) throws Exception {
        call(HttpMethod.PATCH, SERVICES + "/" + serviceId + "/status", adminToken, "{\"active\":" + active + "}");
    }

    // --- cache and events

    protected boolean hasKey(String key) {
        return Boolean.TRUE.equals(redis.hasKey(key));
    }

    protected static boolean eventually(BooleanSupplier condition) throws InterruptedException {
        for (int i = 0; i < 50; i++) {
            if (condition.getAsBoolean()) {
                return true;
            }
            Thread.sleep(100);
        }
        return condition.getAsBoolean();
    }

    /** The next catalog event, or null when none arrives within the timeout. */
    protected Event nextEvent(long timeoutMillis) throws IOException {
        Message message = rabbitTemplate.receive(CATALOG_EVENTS_QUEUE, timeoutMillis);
        if (message == null) {
            return null;
        }
        return new Event(message.getMessageProperties().getReceivedRoutingKey(),
                objectMapper.readTree(message.getBody()));
    }

    /** Publishes a MS-Medical-Professionals event the way that service does: JSON on its exchange. */
    protected void publishMedpEvent(String routingKey, UUID specialistId) {
        rabbitTemplate.convertAndSend(MEDP_EXCHANGE, routingKey, java.util.Map.of("specialistId", specialistId.toString()));
    }

    protected void publishRawMedpMessage(String routingKey, String body) {
        MessageProperties properties = new MessageProperties();
        properties.setContentType(MediaType.APPLICATION_JSON_VALUE);
        rabbitTemplate.send(MEDP_EXCHANGE, routingKey, MessageBuilder.withBody(body.getBytes())
                .andProperties(properties).build());
    }

    private static int freePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException exception) {
            throw new IllegalStateException("No free port for the gRPC server", exception);
        }
    }
}
