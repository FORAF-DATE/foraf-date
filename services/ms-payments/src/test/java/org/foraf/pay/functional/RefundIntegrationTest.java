package org.foraf.pay.functional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stripe.net.Webhook;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import org.foraf.pay.adapter.in.scheduling.ForfeitJob;
import org.foraf.pay.application.port.PaymentGateway;
import org.foraf.pay.application.port.PaymentRepository;
import org.foraf.pay.application.port.RequestKey;
import org.foraf.pay.config.MessagingConfig;
import org.foraf.pay.domain.Movement;
import org.foraf.pay.domain.Payment;
import org.foraf.pay.domain.PaymentStatus;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.kafka.KafkaContainer;

/** From the events of an appointment to the money given back, through Kafka, RabbitMQ and DynamoDB. */
@SpringBootTest(properties = {"pay.gateway=fake", "pay.stripe.webhook-secret=whsec_test",
        "pay.dynamodb.create-tables=true", "pay.reconcile-interval=1h", "pay.forfeit-interval=1h",
        "pay.outbox-interval=200ms", "spring.rabbitmq.listener.simple.retry.initial-interval=100ms",
        "spring.rabbitmq.listener.simple.retry.max-interval=200ms"})
@AutoConfigureMockMvc
class RefundIntegrationTest {

    private static final GenericContainer<?> DYNAMODB =
            new GenericContainer<>("amazon/dynamodb-local:2.6.1").withExposedPorts(8000);

    private static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:3.9.1");
    private static final GenericContainer<?> RABBITMQ =
            new GenericContainer<>("rabbitmq:3.13-alpine").withExposedPorts(5672)
                    .waitingFor(Wait.forLogMessage(".*Server startup complete.*\\n", 1));

    static {
        KAFKA.start();
        RABBITMQ.start();
        DYNAMODB.start();
        // DynamoDB Local accepts any credentials and region.
        System.setProperty("aws.accessKeyId", "test");
        System.setProperty("aws.secretAccessKey", "test");
        System.setProperty("aws.region", "us-east-1");
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) throws NoSuchAlgorithmException {
        KeyPairGenerator keys = KeyPairGenerator.getInstance("RSA");
        keys.initialize(2048);
        String publicKey = Base64.getEncoder().encodeToString(keys.generateKeyPair().getPublic().getEncoded());
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        registry.add("spring.rabbitmq.host", RABBITMQ::getHost);
        registry.add("spring.rabbitmq.port", () -> RABBITMQ.getMappedPort(5672));
        registry.add("pay.jwt.public-key-b64", () -> publicKey);
        registry.add("pay.dynamodb.endpoint",
                () -> "http://" + DYNAMODB.getHost() + ":" + DYNAMODB.getMappedPort(8000));
    }

    @Autowired
    private MockMvc mvc;
    @Autowired
    private PaymentRepository payments;
    @Autowired
    private PaymentGateway gateway;
    @Autowired
    private KafkaTemplate<String, String> kafka;
    @Autowired
    private RabbitTemplate rabbit;
    @Autowired
    private ForfeitJob forfeits;

    @Test
    void aCancelledAppointmentIsRefundedOnce() throws Exception {
        Payment payment = paidOnline();

        tell("AppointmentCancelled", payment, Instant.now());
        tell("AppointmentCancelled", payment, Instant.now());

        await(() -> statusOf(payment) == PaymentStatus.REFUNDED);
    }

    @Test
    void cashStaysPendingUntilItIsDelivered() throws Exception {
        Payment payment = Payment.atCounter(UUID.randomUUID(), UUID.randomUUID(), 1500, "USD", UUID.randomUUID(),
                Instant.now());
        payments.create(payment, Movement.charge(payment, payment.registeredBy(), Instant.now()), key(payment));

        tell("AppointmentCancelled", payment, Instant.now());

        await(() -> statusOf(payment) == PaymentStatus.REFUND_PENDING);
    }

    @Test
    void aNoShowNobodyAskedAboutInTimeIsForfeited() throws Exception {
        Payment old = paidOnline();
        Payment recent = paidOnline();
        tell("AppointmentNoShow", old, Instant.now().minus(Duration.ofDays(3)));
        tell("AppointmentNoShow", recent, Instant.now());
        await(() -> deadlineOf(old) != null && deadlineOf(recent) != null);

        await(() -> {
            forfeits.run();
            return statusOf(old) == PaymentStatus.FORFEITED;
        });

        assertEquals(PaymentStatus.PAID, statusOf(recent));
    }

    @Test
    void moneyTakenAfterTheSlotWasReleasedIsRefunded() throws Exception {
        Payment payment = started();
        payments.update(payment.to(PaymentStatus.CANCELLED, Instant.now()), null);
        String body = "{\"type\":\"payment_intent.succeeded\",\"data\":{\"object\":{\"id\":\""
                + payment.providerPaymentId() + "\",\"metadata\":{\"paymentId\":\"" + payment.id() + "\"}}}}";
        long now = Instant.now().getEpochSecond();

        mvc.perform(post("/api/v1/payments/webhooks/stripe").content(body).header("Stripe-Signature",
                        "t=" + now + ",v1=" + Webhook.Util.computeHmacSha256("whsec_test", now + "." + body)))
                .andExpect(status().isOk());

        await(() -> statusOf(payment) == PaymentStatus.REFUNDED);
    }

    @Test
    void aJobThatKeepsFailingEndsInTheDeadLetterQueue() {
        rabbit.convertAndSend(MessagingConfig.REFUND_QUEUE, "not-a-payment");

        Message dead = rabbit.receive(MessagingConfig.REFUND_DEAD_LETTER_QUEUE, 30_000);

        assertNotNull(dead);
    }

    private Payment paidOnline() {
        Payment payment = started();
        Payment paid = payment.to(PaymentStatus.PAID, Instant.now());
        payments.update(paid, Movement.charge(paid, paid.registeredBy(), Instant.now()));
        return paid;
    }

    private Payment started() {
        Payment payment = Payment.online(UUID.randomUUID(), UUID.randomUUID(), 1500, "USD", UUID.randomUUID(),
                Instant.now());
        payments.create(payment, null, key(payment));
        Payment referenced = payment.withProviderPaymentId(gateway.open(payment).reference(), Instant.now());
        payments.update(referenced, null);
        return referenced;
    }

    private static RequestKey key(Payment payment) {
        return new RequestKey(payment.registeredBy(), UUID.randomUUID().toString(), "hash");
    }

    private void tell(String type, Payment payment, Instant startAt) throws Exception {
        kafka.send("appointments.events", payment.appointmentId().toString(), "{\"type\":\"" + type
                + "\",\"appointmentId\":\"" + payment.appointmentId() + "\",\"startAt\":\"" + startAt
                + "\",\"cause\":\"PATIENT\"}").get();
    }

    private PaymentStatus statusOf(Payment payment) {
        return payments.findById(payment.id()).orElseThrow().status();
    }

    private Instant deadlineOf(Payment payment) {
        return payments.findById(payment.id()).orElseThrow().refund().deadline();
    }

    private static void await(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 30_000;
        while (!condition.getAsBoolean()) {
            if (System.currentTimeMillis() > deadline) {
                throw new AssertionError("The expected change did not happen in time");
            }
            Thread.sleep(200);
        }
    }
}
