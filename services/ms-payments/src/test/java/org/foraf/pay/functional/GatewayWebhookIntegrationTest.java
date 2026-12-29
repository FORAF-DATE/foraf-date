package org.foraf.pay.functional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stripe.net.Webhook;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import org.foraf.pay.adapter.in.scheduling.PaymentReconciliationJob;
import org.foraf.pay.application.port.PaymentGateway;
import org.foraf.pay.application.port.PaymentRepository;
import org.foraf.pay.application.port.RequestKey;
import org.foraf.pay.domain.Payment;
import org.foraf.pay.domain.PaymentStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;

@SpringBootTest(properties = {"pay.gateway=fake", "pay.stripe.webhook-secret=whsec_test",
        "pay.dynamodb.create-tables=true", "pay.reconcile-interval=1h",
        "pay.outbox-interval=1h", "pay.payment-timeout=10m"})
@AutoConfigureMockMvc
class GatewayWebhookIntegrationTest {

    private static final GenericContainer<?> DYNAMODB =
            new GenericContainer<>("amazon/dynamodb-local:2.6.1").withExposedPorts(8000);

    static {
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
    private PaymentReconciliationJob job;

    @Test
    void rejectsUnsignedAndForgedNotices() throws Exception {
        Payment payment = started(Instant.now());
        String body = notice(payment, "payment_intent.succeeded");

        mvc.perform(post("/api/v1/payments/webhooks/stripe").content(body)).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/payments/webhooks/stripe").content(body)
                        .header("Stripe-Signature", signature(body, "whsec_other")))
                .andExpect(status().isBadRequest());

        assertEquals(PaymentStatus.PROCESSING, statusOf(payment));
    }

    @Test
    void aSignedNoticeSettlesThePaymentOnce() throws Exception {
        Payment payment = started(Instant.now());

        send(notice(payment, "payment_intent.succeeded"));
        send(notice(payment, "payment_intent.succeeded"));

        assertEquals(PaymentStatus.PAID, statusOf(payment));
    }

    @Test
    void aRejectedCardFreesTheAppointment() throws Exception {
        Payment payment = started(Instant.now());

        send(notice(payment, "payment_intent.payment_failed"));

        assertEquals(PaymentStatus.CANCELLED, statusOf(payment));
        assertEquals(true, payments.findByAppointment(payment.appointmentId()).isEmpty());
    }

    @Test
    void theJobCancelsAnAbandonedAttempt() {
        Payment abandoned = started(Instant.now().minusSeconds(660));
        Payment recent = started(Instant.now());

        job.run();

        assertEquals(PaymentStatus.CANCELLED, statusOf(abandoned));
        assertEquals(PaymentStatus.PROCESSING, statusOf(recent));
    }

    private Payment started(Instant createdAt) {
        Payment payment = Payment.online(UUID.randomUUID(), UUID.randomUUID(), 1500, "USD", UUID.randomUUID(),
                createdAt);
        payments.create(payment, null,
                new RequestKey(payment.registeredBy(), UUID.randomUUID().toString(), "hash"));
        Payment referenced = payment.withProviderPaymentId(gateway.open(payment).reference(), createdAt);
        payments.update(referenced, null);
        return referenced;
    }

    private PaymentStatus statusOf(Payment payment) {
        return payments.findById(payment.id()).orElseThrow().status();
    }

    private void send(String body) throws Exception {
        mvc.perform(post("/api/v1/payments/webhooks/stripe").content(body)
                        .header("Stripe-Signature", signature(body, "whsec_test")))
                .andExpect(status().isOk());
    }

    private static String notice(Payment payment, String type) {
        return "{\"type\":\"" + type + "\",\"data\":{\"object\":{\"id\":\"" + payment.providerPaymentId()
                + "\",\"metadata\":{\"paymentId\":\"" + payment.id() + "\"}}}}";
    }

    private static String signature(String body, String secret) throws Exception {
        long now = Instant.now().getEpochSecond();
        return "t=" + now + ",v1=" + Webhook.Util.computeHmacSha256(secret, now + "." + body);
    }
}
