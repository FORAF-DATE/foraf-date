package org.foraf.pay.functional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import io.grpc.Server;
import io.grpc.ServerBuilder;
import io.grpc.stub.StreamObserver;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.foraf.pay.adapter.out.grpc.proto.CatalogValidationServiceGrpc;
import org.foraf.pay.application.command.RefundHandler;
import org.foraf.pay.domain.RefundCause;
import org.foraf.pay.adapter.out.grpc.proto.StandardPriceRequest;
import org.foraf.pay.adapter.out.grpc.proto.StandardPriceResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.kafka.KafkaContainer;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;

/** The payment endpoints against DynamoDB and Kafka, with stand-ins for the services this one calls. */
@SpringBootTest(properties = {"pay.gateway=fake", "pay.dynamodb.create-tables=true", "pay.reconcile-interval=1h",
        "pay.outbox-interval=200ms",
        "pay.receipt-interval=200ms", "pay.s3.create-bucket=true", "pay.auth.session-cache-ttl=0s"})
@AutoConfigureMockMvc
class PaymentApiIntegrationTest {

    private static final String API = "/api/v1/payments";
    private static final GenericContainer<?> DYNAMODB =
            new GenericContainer<>("amazon/dynamodb-local:2.6.1").withExposedPorts(8000);
    private static final GenericContainer<?> S3 = new GenericContainer<>(
            "motoserver/moto@sha256:9d6a02f85c40484818cece7a5f54cb27ca4a5eabcfe395c8da1462dcd4997219")
            .withExposedPorts(5000);
    private static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:3.9.1");
    private static final KeyPair KEYS;
    private static final ObjectMapper JSON = new ObjectMapper();

    /** What the stand-ins answer. */
    private static volatile UUID patientOfAppointment;
    private static volatile boolean payable;
    private static volatile long priceCents;
    private static final List<String> EXTENSIONS = new CopyOnWriteArrayList<>();

    private static final List<String> RELEASED = new CopyOnWriteArrayList<>();

    static {
        DYNAMODB.start();
        KAFKA.start();
        S3.start();
        System.setProperty("aws.accessKeyId", "test");
        System.setProperty("aws.secretAccessKey", "test");
        System.setProperty("aws.region", "us-east-1");
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            KEYS = generator.generateKeyPair();
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static final HttpServer PLATFORM = platform();
    private static final Server CATALOG = catalog();

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        String platform = "http://localhost:" + PLATFORM.getAddress().getPort();
        registry.add("pay.jwt.public-key-b64",
                () -> Base64.getEncoder().encodeToString(KEYS.getPublic().getEncoded()));
        registry.add("pay.auth.base-url", () -> platform);
        registry.add("pay.appointments.base-url", () -> platform);
        registry.add("pay.appointments.secret", () -> "secret");
        registry.add("pay.patients.base-url", () -> platform);
        registry.add("pay.patients.secret", () -> "secret");
        registry.add("pay.s3.endpoint", () -> "http://" + S3.getHost() + ":" + S3.getMappedPort(5000));
        registry.add("pay.catalog.grpc-address", () -> "localhost:" + CATALOG.getPort());
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        registry.add("pay.dynamodb.endpoint",
                () -> "http://" + DYNAMODB.getHost() + ":" + DYNAMODB.getMappedPort(8000));
    }

    @Autowired
    private MockMvc mvc;
    @Autowired
    private RefundHandler refunds;
    @Autowired
    private S3Client s3;

    private final UUID patient = UUID.randomUUID();
    private final UUID appointment = UUID.randomUUID();

    @BeforeEach
    void reset() {
        patientOfAppointment = patient;
        payable = true;
        priceCents = 1500;
        EXTENSIONS.clear();
        RELEASED.clear();
    }

    @Test
    void anOnlineAttemptIsContinuedAndCancelledAndItsEventsArePublished() throws Exception {
        String token = token("PATIENT", patient);

        JsonNode started = send(start(API + "/intents", token), 201);
        JsonNode again = send(start(API + "/intents", token), 201);

        String paymentId = started.at("/payment/paymentId").asText();
        assertEquals(paymentId, again.at("/payment/paymentId").asText());
        assertEquals("15.00", started.at("/payment/amount").asText());
        assertEquals("PENDING", started.at("/payment/status").asText());
        assertTrue(started.path("clientSecret").asText().startsWith("fake_"));
        assertEquals(List.of("PAYING"), EXTENSIONS);
        assertEquals("CANCELLED", send(post(API + "/intents/" + paymentId + "/cancel")
                .header("Authorization", "Bearer " + token), 200).path("status").asText());
        assertEquals(List.of("/internal/v1/appointments/" + appointment + "/hold"), RELEASED);
        assertEquals(List.of("PaymentProcessing", "PaymentCancelled"), published(2));
    }

    @Test
    void cashAtTheDeskIsPaidAtOnceAndSeenByItsOwnerOnly() throws Exception {
        String reception = token("RECEPTIONIST", UUID.randomUUID());

        assertEquals("PAID", send(start(API + "/counter", reception), 201).path("status").asText());

        assertEquals(List.of("PaymentApproved"), published(1));
        String owner = token("PATIENT", patient);
        assertEquals("COUNTER", send(read(API + "/appointments/" + appointment, owner), 200).path("method").asText());
        assertEquals(1, send(read(API + "/me", owner), 200).size());
        send(read(API + "/appointments/" + appointment, token("PATIENT", UUID.randomUUID())), 404);
    }

    @Test
    void nothingIsChargedWithoutAPriceOrForAnAppointmentThatCannotBePaid() throws Exception {
        String token = token("PATIENT", patient);
        priceCents = 0;
        send(start(API + "/intents", token), 409);
        priceCents = 1500;
        payable = false;
        send(start(API + "/intents", token), 409);
        payable = true;
        send(start(API + "/intents", token("PATIENT", UUID.randomUUID())), 404);

        send(start(API + "/intents", token("RECEPTIONIST", UUID.randomUUID())), 403);
        send(start(API + "/counter", token), 403);
        assertTrue(EXTENSIONS.isEmpty());
    }

    @Test
    void aNoShowIsAuthorizedByTheAdministratorAndItsCashDeliveredOnce() throws Exception {
        String reception = token("RECEPTIONIST", UUID.randomUUID());
        String admin = token("ADMIN", UUID.randomUUID());
        String paymentId = send(start(API + "/counter", reception), 201).path("paymentId").asText();
        refunds.noShow(appointment, Instant.now());

        JsonNode waiting = send(read(API + "/refunds/pending-authorization", admin), 200);
        assertTrue(waiting.toString().contains(paymentId));
        assertTrue(waiting.toString().contains("Ana Perez"));
        assertEquals(false, send(read(API + "/refunds/lookup?identification=1710034065", reception), 200)
                .at("/refunds/0/authorized").asBoolean());
        assertEquals("NOT_AUTHORIZED", send(post(API + "/" + paymentId + "/refunds/delivery")
                .header("Authorization", "Bearer " + reception), 409).path("code").asText());

        send(authorization(paymentId, admin, " "), 400);
        send(authorization(paymentId, reception, "Medical emergency"), 403);
        assertEquals("REFUND_PENDING",
                send(authorization(paymentId, admin, "Medical emergency"), 200).path("status").asText());
        assertEquals("ALREADY_AUTHORIZED",
                send(authorization(paymentId, admin, "Medical emergency"), 409).path("code").asText());

        assertEquals(true, send(read(API + "/refunds/lookup?identification=1710034065", reception), 200)
                .at("/refunds/0/authorized").asBoolean());
        assertEquals("REFUNDED", send(post(API + "/" + paymentId + "/refunds/delivery")
                .header("Authorization", "Bearer " + reception), 200).path("status").asText());
        assertEquals("ALREADY_DELIVERED", send(post(API + "/" + paymentId + "/refunds/delivery")
                .header("Authorization", "Bearer " + reception), 409).path("code").asText());

        assertEquals(0, send(read(API + "/refunds/lookup?identification=1710034065", reception), 200)
                .path("refunds").size());
        assertEquals(0, send(read(API + "/refunds/lookup?identification=0999999999", reception), 200)
                .path("refunds").size());
        send(read(API + "/refunds/lookup?identification=123", reception), 400);
        send(read(API + "/refunds/pending-authorization", reception), 403);
        send(read(API + "/refunds/lookup?identification=1710034065", token("PATIENT", patient)), 403);
    }

    @Test
    void theCashDeskListsTheDayAndItsTotalsMatch() throws Exception {
        String reception = token("RECEPTIONIST", UUID.randomUUID());
        // The other tests of this class add movements to the same day.
        double before = send(read(API + "/movements/daily-closing", reception), 200).at("/cash/balance").asDouble();

        String paymentId = send(start(API + "/counter", reception), 201).path("paymentId").asText();

        JsonNode closing = send(read(API + "/movements/daily-closing", reception), 200);
        assertEquals(before + 15, closing.at("/cash/balance").asDouble());
        JsonNode listed = send(read(API + "/movements", reception), 200);
        JsonNode mine = null;
        for (JsonNode movement : listed) {
            if (paymentId.equals(movement.path("paymentId").asText())) {
                mine = movement;
            }
        }
        assertEquals("CHARGE", mine.path("type").asText());
        assertEquals("Ana Perez", mine.path("patientName").asText());
        assertEquals("15.00", mine.path("amount").asText());
        assertEquals(0, send(read(API + "/movements?date=2020-01-01", reception), 200).size());
        send(read(API + "/movements?date=yesterday", reception), 400);

        refunds.noShow(appointment, Instant.now());
        assertTrue(send(read(API + "/me", token("PATIENT", patient)), 200).at("/0/refundDeadline").isTextual()
                || send(read(API + "/me", token("PATIENT", patient)), 200).at("/0/refundDeadline").isNumber());

        send(read(API + "/movements", token("PATIENT", patient)), 403);
        send(read(API + "/movements/daily-closing", token("OPHTHALMOLOGIST", UUID.randomUUID())), 403);
    }

    @Test
    void aPaymentGetsAReceiptThatOnlyItsOwnerDownloadsAndAnyoneCanVerify() throws Exception {
        String reception = token("RECEPTIONIST", UUID.randomUUID());
        String owner = token("PATIENT", patient);
        String paymentId = send(start(API + "/counter", reception), 201).path("paymentId").asText();
        String receiptUrl = API + "/" + paymentId + "/receipt";

        JsonNode receipt = issued(receiptUrl, owner);
        assertEquals("15.00", receipt.at("/payment/amount").asText());
        assertEquals("General consultation", receipt.at("/appointment/service").asText());
        assertEquals("BEING_GENERATED", send(read(receiptUrl + ".pdf", owner), 202).path("code").asText());

        // The function that draws the PDF leaves it next to the document.
        String key = "receipts/" + paymentId + "-CHARGE";
        assertEquals(receipt, JSON.readTree(s3Text(key + ".json")));
        s3.putObject(request -> request.bucket("foraf-receipts").key(key + ".pdf"),
                RequestBody.fromString("%PDF-test"));
        var download = mvc.perform(read(receiptUrl + ".pdf", reception)).andReturn().getResponse();
        assertEquals("%PDF-test", download.getContentAsString());

        send(read(receiptUrl, token("PATIENT", UUID.randomUUID())), 404);
        send(read(receiptUrl + "?type=REFUND", owner), 404);

        String verify = API + "/receipts/verify/" + receipt.path("verificationCode").asText();
        JsonNode verified = send(get(verify), 200);
        assertEquals("VALID", verified.path("status").asText());
        assertEquals(4, verified.size());
        send(get(API + "/receipts/verify/unknown"), 404);

        refunds.refundAppointment(appointment, RefundCause.CLINIC);
        refunds.deliver(UUID.fromString(paymentId), UUID.randomUUID());

        assertEquals("REFUNDED", send(get(verify), 200).path("status").asText());
        JsonNode voucher = issued(receiptUrl + "?type=REFUND", owner);
        assertEquals("REFUNDED", voucher.at("/payment/status").asText());
        assertEquals(receipt.path("appointment"), voucher.path("appointment"));
    }

    private String s3Text(String key) {
        return s3.getObjectAsBytes(request -> request.bucket("foraf-receipts").key(key)).asUtf8String();
    }

    /** The receipt, once the job has saved it in both places. */
    private JsonNode issued(String url, String token) throws Exception {
        Instant end = Instant.now().plusSeconds(30);
        while (true) {
            var response = mvc.perform(read(url, token)).andReturn().getResponse();
            if (response.getStatus() == 200 || Instant.now().isAfter(end)) {
                assertEquals(200, response.getStatus(), response.getContentAsString());
                // The document is stored in S3 right after it can be read here.
                Thread.sleep(500);
                return JSON.readTree(response.getContentAsString());
            }
            Thread.sleep(200);
        }
    }

    private MockHttpServletRequestBuilder authorization(String paymentId, String token, String reason) {
        return post(API + "/" + paymentId + "/refunds/authorization").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"" + reason + "\"}");
    }

    private MockHttpServletRequestBuilder start(String path, String token) {
        return post(path).header("Authorization", "Bearer " + token)
                .header("Idempotency-Key", appointment.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"appointmentId\":\"" + appointment + "\"}");
    }

    private static MockHttpServletRequestBuilder read(String path, String token) {
        return get(path).header("Authorization", "Bearer " + token);
    }

    private JsonNode send(MockHttpServletRequestBuilder request, int status) throws Exception {
        var response = mvc.perform(request).andReturn().getResponse();
        assertEquals(status, response.getStatus(), response.getContentAsString());
        return JSON.readTree(response.getContentAsString());
    }

    /** The types published for this appointment, once there are as many as expected. */
    private List<String> published(int expected) throws IOException {
        List<String> types = new ArrayList<>();
        try (var consumer = new KafkaConsumer<>(Map.<String, Object>of("bootstrap.servers",
                KAFKA.getBootstrapServers(), "group.id", UUID.randomUUID().toString(), "auto.offset.reset",
                "earliest"), new StringDeserializer(), new StringDeserializer())) {
            consumer.subscribe(List.of("payments.events"));
            Instant end = Instant.now().plusSeconds(30);
            while (types.size() < expected && Instant.now().isBefore(end)) {
                for (var record : consumer.poll(Duration.ofMillis(200))) {
                    if (record.key().equals(appointment.toString())) {
                        types.add(JSON.readTree(record.value()).path("type").asText());
                    }
                }
            }
        }
        return types;
    }

    private static String token(String role, UUID subject) throws Exception {
        SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), new JWTClaimsSet.Builder()
                .issuer("ms-auth").audience("foraf-date").subject(subject.toString())
                .jwtID(UUID.randomUUID().toString()).claim("role", role)
                .expirationTime(Date.from(Instant.now().plusSeconds(600))).build());
        jwt.sign(new RSASSASigner((RSAPrivateKey) KEYS.getPrivate()));
        return jwt.serialize();
    }

    /** The session check of MS-Auth and the internal endpoints of MS-Appointments. */
    private static HttpServer platform() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext("/", exchange -> {
                try (exchange) {
                    String path = exchange.getRequestURI().getPath();
                    if (path.endsWith("/payability")) {
                        byte[] body = JSON.writeValueAsBytes(Map.of("appointmentId", path.split("/")[4],
                                "patientId", patientOfAppointment, "payable", payable));
                        exchange.getResponseHeaders().add("Content-Type", "application/json");
                        exchange.sendResponseHeaders(200, body.length);
                        exchange.getResponseBody().write(body);
                        return;
                    }
                    // MS-Patients: one person, the patient of the appointment being tested.
                    if (path.startsWith("/internal/v1/patients/")) {
                        byte[] body = JSON.writeValueAsBytes(List.of(Map.of("patientId", patientOfAppointment,
                                "fullName", "Ana Perez", "identificationNumber", "1710034065")));
                        exchange.getResponseHeaders().add("Content-Type", "application/json");
                        exchange.sendResponseHeaders(200, body.length);
                        exchange.getResponseBody().write(body);
                        return;
                    }
                    if (path.endsWith("/receipt-details")) {
                        byte[] body = JSON.writeValueAsBytes(Map.of("service", "General consultation",
                                "specialist", "Dr. Vera", "startAt", "2030-01-01T15:00:00Z"));
                        exchange.getResponseHeaders().add("Content-Type", "application/json");
                        exchange.sendResponseHeaders(200, body.length);
                        exchange.getResponseBody().write(body);
                        return;
                    }
                    if ("DELETE".equals(exchange.getRequestMethod())) {
                        RELEASED.add(path);
                    }
                    if (path.endsWith("/hold-extension")) {
                        String sent = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                        EXTENSIONS.add(JSON.readTree(sent).path("reason").asText());
                    }
                    exchange.sendResponseHeaders(204, -1);
                }
            });
            server.start();
            return server;
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static Server catalog() {
        try {
            return ServerBuilder.forPort(0).addService(new CatalogValidationServiceGrpc.CatalogValidationServiceImplBase() {
                @Override
                public void getStandardPrice(StandardPriceRequest request,
                                             StreamObserver<StandardPriceResponse> observer) {
                    observer.onNext(StandardPriceResponse.newBuilder().setAmountCents(priceCents)
                            .setCurrency("USD").build());
                    observer.onCompleted();
                }
            }).build().start();
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
