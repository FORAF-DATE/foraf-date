package org.foraf.pay.adapter.out.dynamodb;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Comparator;
import org.foraf.pay.application.port.EventOutbox;
import org.foraf.pay.application.port.PaymentEvent;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import org.foraf.pay.application.port.PaymentConflictException;
import org.foraf.pay.application.port.PaymentRepository;
import org.foraf.pay.application.port.RequestKey;
import org.foraf.pay.domain.Movement;
import org.foraf.pay.domain.Payment;
import org.foraf.pay.domain.PaymentMethod;
import org.foraf.pay.domain.PaymentStatus;
import org.foraf.pay.domain.Receipt;
import org.foraf.pay.domain.Refund;
import org.foraf.pay.domain.RefundCause;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.Delete;
import software.amazon.awssdk.services.dynamodb.model.Put;
import software.amazon.awssdk.services.dynamodb.model.TransactWriteItem;
import software.amazon.awssdk.services.dynamodb.model.TransactionCanceledException;

/** Every change of a payment is one DynamoDB transaction, guarded by conditions. */
@Repository
class DynamoPaymentRepository implements PaymentRepository, EventOutbox {

    private static final Duration KEY_LIFETIME = Duration.ofHours(24);

    private final DynamoDbClient dynamoDb;
    private final ZoneId clinicZone;
    private final Clock clock = Clock.systemUTC();

    private final ObjectMapper json;

    DynamoPaymentRepository(DynamoDbClient dynamoDb, ObjectMapper json,
                            @Value("${pay.clinic-zone}") ZoneId clinicZone) {
        this.dynamoDb = dynamoDb;
        this.json = json;
        this.clinicZone = clinicZone;
    }

    @Override
    public Payment create(Payment payment, Movement charge, RequestKey request) {
        String key = request.userId() + "#" + request.key();
        Instant now = clock.instant();
        var writes = new ArrayList<TransactWriteItem>();
        // An expired key may still be there: DynamoDB removes it some time later.
        writes.add(put(Put.builder().tableName("idempotency_keys")
                .item(Map.of("key", text(key),
                        "requestHash", text(request.requestHash()),
                        "paymentId", text(payment.id()),
                        PaymentTables.TTL_ATTRIBUTE, number(now.plus(KEY_LIFETIME).getEpochSecond())))
                .conditionExpression("attribute_not_exists(#key) OR #expires < :now")
                .expressionAttributeNames(Map.of("#key", "key", "#expires", PaymentTables.TTL_ATTRIBUTE))
                .expressionAttributeValues(Map.of(":now", number(now.getEpochSecond())))));
        writes.add(put(Put.builder().tableName("appointment_payment_locks")
                .item(Map.of("appointmentId", text(payment.appointmentId()), "paymentId", text(payment.id())))
                .conditionExpression("attribute_not_exists(appointmentId)")));
        writes.add(put(Put.builder().tableName("payments")
                .item(item(payment))
                .conditionExpression("attribute_not_exists(paymentId)")));
        if (charge != null) {
            writes.add(movementPut(charge));
            writes.add(receiptDue(charge));
        }
        writes.add(eventPut(payment));
        try {
            dynamoDb.transactWriteItems(transaction -> transaction.transactItems(writes));
            return payment;
        } catch (TransactionCanceledException cancelled) {
            return repeated(key, request, now, cancelled);
        }
    }

    /** Why nothing was stored: the same request again, a reused key or an appointment already being paid. */
    private Payment repeated(String key, RequestKey request, Instant now, TransactionCanceledException cancelled) {
        Map<String, AttributeValue> stored = get("idempotency_keys", "key", key);
        if (!stored.isEmpty()
                && Long.parseLong(stored.get(PaymentTables.TTL_ATTRIBUTE).n()) >= now.getEpochSecond()) {
            if (!stored.get("requestHash").s().equals(request.requestHash())) {
                throw new PaymentConflictException("The idempotency key was used for another request");
            }
            return findById(UUID.fromString(stored.get("paymentId").s())).orElseThrow();
        }
        if (conditionFailed(cancelled)) {
            throw new PaymentConflictException("The appointment already has a payment");
        }
        throw cancelled;
    }

    @Override
    public void update(Payment payment, Movement movement) {
        var writes = new ArrayList<TransactWriteItem>();
        writes.add(put(Put.builder().tableName("payments")
                .item(item(payment))
                .conditionExpression("#version = :previous")
                .expressionAttributeNames(Map.of("#version", "version"))
                .expressionAttributeValues(Map.of(":previous", number(payment.version() - 1)))));
        if (movement != null) {
            writes.add(movementPut(movement));
            writes.add(receiptDue(movement));
        }
        // Saving the reference of the gateway changes nothing others follow.
        // Nor does the deadline of a no-show: the payment stays paid.
        if (payment.status() != PaymentStatus.PROCESSING && payment.refund().deadline() == null) {
            writes.add(eventPut(payment));
        }
        if (!payment.status().holdsAppointment()) {
            writes.add(TransactWriteItem.builder().delete(Delete.builder()
                    .tableName("appointment_payment_locks")
                    .key(Map.of("appointmentId", text(payment.appointmentId())))
                    .conditionExpression("paymentId = :payment")
                    .expressionAttributeValues(Map.of(":payment", text(payment.id())))
                    .build()).build());
        }
        try {
            dynamoDb.transactWriteItems(transaction -> transaction.transactItems(writes));
        } catch (TransactionCanceledException cancelled) {
            if (conditionFailed(cancelled)) {
                throw new PaymentConflictException("The payment changed in the meantime");
            }
            throw cancelled;
        }
    }

    @Override
    public Optional<Payment> findById(UUID paymentId) {
        Map<String, AttributeValue> item = get("payments", "paymentId", paymentId.toString());
        return item.isEmpty() ? Optional.empty() : Optional.of(payment(item));
    }

    @Override
    public Optional<Payment> findByAppointment(UUID appointmentId) {
        Map<String, AttributeValue> lock = get("appointment_payment_locks", "appointmentId", appointmentId.toString());
        return lock.isEmpty() ? Optional.empty() : findById(UUID.fromString(lock.get("paymentId").s()));
    }

    @Override
    public List<Payment> findByPatient(UUID patientId) {
        return dynamoDb.queryPaginator(request -> request.tableName("payments")
                        .indexName("byPatient")
                        .keyConditionExpression("patientId = :patient")
                        .expressionAttributeValues(Map.of(":patient", text(patientId)))
                        .scanIndexForward(false))
                .items().stream()
                .map(DynamoPaymentRepository::payment)
                .toList();
    }

    @Override
    public List<Movement> findMovements(LocalDate day) {
        return dynamoDb.queryPaginator(request -> request.tableName("movements")
                        .indexName("byDay")
                        .keyConditionExpression("#day = :day")
                        .expressionAttributeNames(Map.of("#day", "day"))
                        .expressionAttributeValues(Map.of(":day", text(day))))
                .items().stream()
                .map(DynamoPaymentRepository::movement)
                .sorted(Comparator.comparing(Movement::createdAt))
                .toList();
    }

    @Override
    public List<EventOutbox.Pending> pending() {
        // Published events are deleted, so the table only holds what is waiting.
        return dynamoDb.scanPaginator(request -> request.tableName("outbox_events").consistentRead(true))
                .items().stream()
                .sorted(Comparator.comparing((Map<String, AttributeValue> item) ->
                        Instant.parse(item.get("occurredAt").s())))
                .map(item -> new EventOutbox.Pending(UUID.fromString(item.get("eventId").s()), item.get("key").s(),
                        item.get("payload").s()))
                .toList();
    }

    @Override
    public void published(UUID eventId) {
        dynamoDb.deleteItem(request -> request.tableName("outbox_events").key(Map.of("eventId", text(eventId))));
    }

    private TransactWriteItem eventPut(Payment payment) {
        PaymentEvent event = PaymentEvent.of(payment);
        try {
            return put(Put.builder().tableName("outbox_events").item(Map.of(
                    "eventId", text(event.eventId()),
                    "key", text(event.appointmentId()),
                    "occurredAt", text(event.occurredAt()),
                    "payload", text(json.writeValueAsString(event)))));
        } catch (JsonProcessingException impossible) {
            throw new IllegalStateException("The event could not be written", impossible);
        }
    }

    @Override
    public List<Payment> findProcessing() {
        return waitingForGateway(PaymentStatus.PROCESSING);
    }

    @Override
    public List<Payment> findPendingRefunds() {
        return waitingForGateway(PaymentStatus.REFUND_PENDING);
    }

    private List<Payment> waitingForGateway(PaymentStatus status) {
        return dynamoDb.queryPaginator(request -> request.tableName("payments")
                        .indexName("byProcessing")
                        .keyConditionExpression("processing = :status")
                        .expressionAttributeValues(Map.of(":status", text(status.name()))))
                .items().stream()
                .map(DynamoPaymentRepository::payment)
                .toList();
    }

    @Override
    public List<Payment> findAwaitingAuthorization(Instant moment) {
        return awaitingRefund("refundDeadline > :moment", moment);
    }

    @Override
    public List<Payment> findRefundDeadlineBefore(Instant moment) {
        return awaitingRefund("refundDeadline <= :moment", moment);
    }

    private List<Payment> awaitingRefund(String deadline, Instant moment) {
        return dynamoDb.queryPaginator(request -> request.tableName("payments")
                        .indexName("byRefundDeadline")
                        .keyConditionExpression("awaitingRefund = :paid AND " + deadline)
                        .expressionAttributeValues(Map.of(":paid", text(PaymentStatus.PAID.name()),
                                ":moment", text(moment))))
                .items().stream()
                .map(DynamoPaymentRepository::payment)
                .toList();
    }

    private Map<String, AttributeValue> get(String table, String keyName, String key) {
        return dynamoDb.getItem(request -> request.tableName(table)
                .key(Map.of(keyName, text(key)))
                .consistentRead(true)).item();
    }

    private static boolean conditionFailed(TransactionCanceledException cancelled) {
        return cancelled.cancellationReasons().stream()
                .anyMatch(reason -> "ConditionalCheckFailed".equals(reason.code()));
    }

    private static TransactWriteItem put(Put.Builder put) {
        return TransactWriteItem.builder().put(put.build()).build();
    }

    private TransactWriteItem movementPut(Movement movement) {
        var item = new HashMap<String, AttributeValue>();
        item.put("movementId", text(movement.id()));
        item.put("paymentId", text(movement.paymentId()));
        item.put("appointmentId", text(movement.appointmentId()));
        item.put("patientId", text(movement.patientId()));
        item.put("type", text(movement.type().name()));
        item.put("method", text(movement.method().name()));
        item.put("amountCents", number(movement.amountCents()));
        item.put("currency", text(movement.currency()));
        item.put("userId", text(movement.userId()));
        item.put("createdAt", text(movement.createdAt().toString()));
        // The cash desk closes by clinic day, not by UTC day.
        item.put("day", text(movement.createdAt().atZone(clinicZone).toLocalDate().toString()));
        return put(Put.builder().tableName("movements")
                .item(item)
                .conditionExpression("attribute_not_exists(movementId)"));
    }

    private static TransactWriteItem receiptDue(Movement movement) {
        return put(Put.builder().tableName("pending_receipts").item(Map.of(
                "receiptId", text(Receipt.idOf(movement.paymentId(), movement.type())),
                "paymentId", text(movement.paymentId()),
                "type", text(movement.type().name()))));
    }

    private static Movement movement(Map<String, AttributeValue> item) {
        return new Movement(item.get("movementId").s(),
                UUID.fromString(item.get("paymentId").s()),
                UUID.fromString(item.get("appointmentId").s()),
                UUID.fromString(item.get("patientId").s()),
                Movement.Type.valueOf(item.get("type").s()),
                PaymentMethod.valueOf(item.get("method").s()),
                Long.parseLong(item.get("amountCents").n()),
                item.get("currency").s(),
                UUID.fromString(item.get("userId").s()),
                Instant.parse(item.get("createdAt").s()));
    }

    private static Map<String, AttributeValue> item(Payment payment) {
        var item = new HashMap<String, AttributeValue>();
        item.put("paymentId", text(payment.id()));
        item.put("appointmentId", text(payment.appointmentId()));
        item.put("patientId", text(payment.patientId()));
        item.put("amountCents", number(payment.amountCents()));
        item.put("currency", text(payment.currency()));
        item.put("method", text(payment.method().name()));
        item.put("status", text(payment.status().name()));
        item.put("registeredBy", text(payment.registeredBy()));
        item.put("version", number(payment.version()));
        item.put("createdAt", text(payment.createdAt().toString()));
        item.put("updatedAt", text(payment.updatedAt().toString()));
        // An index key cannot be empty: the attribute is left out until there is a value.
        if (payment.providerPaymentId() != null) {
            item.put("providerPaymentId", text(payment.providerPaymentId()));
        }
        // Cash is handed out at reception: the gateway has nothing to do with it.
        if (payment.status() == PaymentStatus.PROCESSING
                || payment.status() == PaymentStatus.REFUND_PENDING && payment.method() == PaymentMethod.ONLINE) {
            item.put("processing", text(payment.status().name()));
        }
        Refund refund = payment.refund();
        optional(item, "refundCause", refund.cause());
        optional(item, "refundReason", refund.reason());
        optional(item, "authorizedBy", refund.authorizedBy());
        optional(item, "deliveredBy", refund.deliveredBy());
        if (refund.deadline() != null) {
            item.put("refundDeadline", text(refund.deadline()));
            item.put("awaitingRefund", text(payment.status().name()));
        }
        return item;
    }

    private static Payment payment(Map<String, AttributeValue> item) {
        AttributeValue provider = item.get("providerPaymentId");
        var refund = new Refund(read(item, "refundCause", RefundCause::valueOf),
                read(item, "refundDeadline", Instant::parse),
                read(item, "refundReason", Function.identity()),
                read(item, "authorizedBy", UUID::fromString),
                read(item, "deliveredBy", UUID::fromString));
        return new Payment(UUID.fromString(item.get("paymentId").s()),
                UUID.fromString(item.get("appointmentId").s()),
                UUID.fromString(item.get("patientId").s()),
                Long.parseLong(item.get("amountCents").n()),
                item.get("currency").s(),
                PaymentMethod.valueOf(item.get("method").s()),
                PaymentStatus.valueOf(item.get("status").s()),
                provider == null ? null : provider.s(),
                UUID.fromString(item.get("registeredBy").s()),
                Long.parseLong(item.get("version").n()),
                Instant.parse(item.get("createdAt").s()),
                Instant.parse(item.get("updatedAt").s()),
                refund);
    }

    private static void optional(Map<String, AttributeValue> item, String name, Object value) {
        if (value != null) {
            item.put(name, text(value));
        }
    }

    private static <T> T read(Map<String, AttributeValue> item, String name, Function<String, T> parse) {
        AttributeValue value = item.get(name);
        return value == null ? null : parse.apply(value.s());
    }

    private static AttributeValue text(Object value) {
        return AttributeValue.fromS(value.toString());
    }

    private static AttributeValue number(long value) {
        return AttributeValue.fromN(Long.toString(value));
    }
}
