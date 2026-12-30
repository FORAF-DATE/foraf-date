package org.foraf.pay.adapter.out.dynamodb;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;
import org.foraf.pay.application.port.PaymentConflictException;
import org.foraf.pay.application.port.RequestKey;
import org.foraf.pay.domain.Movement;
import org.foraf.pay.domain.Payment;
import org.foraf.pay.domain.PaymentStatus;
import org.foraf.pay.domain.RefundCause;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;

class PaymentPersistenceIntegrationTest {

    private static final GenericContainer<?> DYNAMODB =
            new GenericContainer<>("amazon/dynamodb-local:2.6.1").withExposedPorts(8000);

    // Late in the evening in UTC, so the clinic day differs from the UTC day.
    private static final Instant NOW = Instant.parse("2026-12-29T02:00:00Z");

    private static DynamoDbClient client;
    private static DynamoPaymentRepository repository;

    @BeforeAll
    static void start() {
        DYNAMODB.start();
        client = DynamoDbClient.builder()
                .endpointOverride(URI.create("http://" + DYNAMODB.getHost() + ":" + DYNAMODB.getMappedPort(8000)))
                .region(Region.US_EAST_1)
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test")))
                .build();
        new LocalTableCreator(client).afterSingletonsInstantiated();
        repository = new DynamoPaymentRepository(client, new com.fasterxml.jackson.databind.ObjectMapper().findAndRegisterModules(), ZoneId.of("America/Guayaquil"));
    }

    @AfterAll
    static void stop() {
        client.close();
        DYNAMODB.stop();
    }

    @Test
    void storesACounterPaymentWithItsCharge() {
        Payment payment = counter(UUID.randomUUID());

        repository.create(payment, Movement.charge(payment, payment.registeredBy(), NOW), key(payment, "a"));

        assertEquals(payment, repository.findById(payment.id()).orElseThrow());
        assertEquals(payment, repository.findByAppointment(payment.appointmentId()).orElseThrow());
        assertEquals("2026-12-28", movement(payment, "CHARGE").get("day").s());
    }

    @Test
    void aRepeatedRequestReturnsTheFirstPayment() {
        Payment first = online(UUID.randomUUID());
        RequestKey request = key(first, "same");
        repository.create(first, null, request);

        Payment repeated = repository.create(online(first.appointmentId()), null, request);

        assertEquals(first, repeated);
        var changed = new RequestKey(request.userId(), request.key(), "something else");
        assertThrows(PaymentConflictException.class,
                () -> repository.create(online(UUID.randomUUID()), null, changed));
    }

    @Test
    void anAppointmentHasOneActivePaymentAtATime() {
        Payment first = online(UUID.randomUUID());
        repository.create(first, null, key(first, "one"));
        Payment second = counter(first.appointmentId());

        assertThrows(PaymentConflictException.class, () -> repository.create(second,
                Movement.charge(second, second.registeredBy(), NOW), key(second, "two")));
        assertTrue(repository.findById(second.id()).isEmpty());
        assertTrue(movement(second, "CHARGE").isEmpty());

        repository.update(first.to(PaymentStatus.PENDING, NOW), null);

        assertTrue(repository.findByAppointment(first.appointmentId()).isEmpty());
        repository.create(second, Movement.charge(second, second.registeredBy(), NOW), key(second, "three"));
        assertEquals(second, repository.findByAppointment(first.appointmentId()).orElseThrow());
    }

    @Test
    void anOutdatedChangeStoresNothing() {
        Payment payment = online(UUID.randomUUID());
        repository.create(payment, null, key(payment, "stale"));
        Payment referenced = payment.withProviderPaymentId("pi_123", NOW);
        repository.update(referenced, null);
        Payment stale = payment.to(PaymentStatus.PAID, NOW);

        assertThrows(PaymentConflictException.class,
                () -> repository.update(stale, Movement.charge(stale, stale.registeredBy(), NOW)));
        assertEquals(referenced, repository.findById(payment.id()).orElseThrow());
        assertTrue(movement(payment, "CHARGE").isEmpty());
    }

    @Test
    void onlyOnlineRefundsWaitForTheGateway() {
        Payment counter = counter(UUID.randomUUID());
        repository.create(counter, Movement.charge(counter, counter.registeredBy(), NOW), key(counter, "cash"));
        repository.update(counter.requestRefund(RefundCause.CLINIC, NOW), null);
        Payment online = online(UUID.randomUUID());
        repository.create(online, null, key(online, "card"));
        Payment paid = online.to(PaymentStatus.PAID, NOW);
        repository.update(paid, Movement.charge(paid, paid.registeredBy(), NOW));
        Payment pending = paid.requestRefund(RefundCause.CLINIC, NOW);
        repository.update(pending, null);

        assertEquals(java.util.List.of(pending), repository.findPendingRefunds());
    }

    @Test
    void theNoShowDeadlineAndWhatFollowsItAreAnnounced() {
        Payment payment = counter(UUID.randomUUID());
        repository.create(payment, Movement.charge(payment, payment.registeredBy(), NOW), key(payment, "missed"));
        Payment waiting = payment.awaitRefundRequest(NOW.plusSeconds(60), NOW);
        repository.update(waiting, null);
        repository.update(waiting.authorizeRefund(UUID.randomUUID(), "Emergency", NOW), null);

        assertEquals(java.util.List.of("PaymentApproved", "RefundWindowOpened", "RefundRequested"),
                announced(payment));
    }

    private static java.util.List<String> announced(Payment payment) {
        return client.scan(request -> request.tableName("outbox_events")).items().stream()
                .filter(item -> item.get("key").s().equals(payment.appointmentId().toString()))
                .map(item -> item.get("payload").s())
                .map(payload -> payload.replaceAll(".*\"type\":\"(\\w+)\".*", "$1"))
                .sorted(java.util.Comparator.comparingInt(java.util.List.of(
                        "PaymentApproved", "RefundWindowOpened", "RefundRequested")::indexOf))
                .toList();
    }

    private static Payment online(UUID appointmentId) {
        return Payment.online(appointmentId, UUID.randomUUID(), 1500, "USD", UUID.randomUUID(), NOW);
    }

    private static Payment counter(UUID appointmentId) {
        return Payment.atCounter(appointmentId, UUID.randomUUID(), 1500, "USD", UUID.randomUUID(), NOW);
    }

    private static RequestKey key(Payment payment, String key) {
        return new RequestKey(payment.registeredBy(), key, "hash");
    }

    private static Map<String, AttributeValue> movement(Payment payment, String type) {
        return client.getItem(request -> request.tableName("movements")
                .key(Map.of("movementId", AttributeValue.fromS(payment.id() + "#" + type)))).item();
    }
}
