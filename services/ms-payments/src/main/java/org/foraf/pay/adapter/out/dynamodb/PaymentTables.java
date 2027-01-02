package org.foraf.pay.adapter.out.dynamodb;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import software.amazon.awssdk.services.dynamodb.model.AttributeDefinition;
import software.amazon.awssdk.services.dynamodb.model.BillingMode;
import software.amazon.awssdk.services.dynamodb.model.CreateTableRequest;
import software.amazon.awssdk.services.dynamodb.model.GlobalSecondaryIndex;
import software.amazon.awssdk.services.dynamodb.model.KeySchemaElement;
import software.amazon.awssdk.services.dynamodb.model.KeyType;
import software.amazon.awssdk.services.dynamodb.model.ProjectionType;
import software.amazon.awssdk.services.dynamodb.model.ScalarAttributeType;

/** Keys and indexes of the service's tables. Every key attribute is a string. */
final class PaymentTables {

    /** Items of {@code idempotency_keys} expire at the epoch second held by this attribute. */
    static final String TTL_TABLE = "idempotency_keys";
    static final String TTL_ATTRIBUTE = "expiresAt";

    static final List<CreateTableRequest> ALL = List.of(
            table("payments", "paymentId",
                    index("byAppointment", "appointmentId"),
                    index("byPatient", "patientId", "createdAt"),
                    index("byProviderPayment", "providerPaymentId"),
                    // Only payments waiting for the gateway, to charge or to refund, carry this attribute.
                    index("byProcessing", "processing", "createdAt"),
                    // Only paid payments of a no-show carry this attribute.
                    index("byRefundDeadline", "awaitingRefund", "refundDeadline")),
            table("movements", "movementId",
                    index("byPayment", "paymentId", "createdAt"),
                    index("byPatient", "patientId", "createdAt"),
                    index("byDay", "day", "createdAt")),
            table("appointment_payment_locks", "appointmentId"),
            table("receipts", "receiptId",
                    index("byPayment", "paymentId"),
                    index("byVerificationCode", "verificationCode")),
            table("pending_receipts", "receiptId"),
            table(TTL_TABLE, "key"),
            table("processed_events", "eventId"),
            table("outbox_events", "eventId"),
            table("job_locks", "job"));

    private record Index(String name, String partitionKey, String sortKey) {
    }

    private PaymentTables() {
    }

    private static Index index(String name, String partitionKey) {
        return new Index(name, partitionKey, null);
    }

    private static Index index(String name, String partitionKey, String sortKey) {
        return new Index(name, partitionKey, sortKey);
    }

    private static CreateTableRequest table(String name, String key, Index... indexes) {
        var attributes = new LinkedHashSet<String>();
        attributes.add(key);
        var secondary = new ArrayList<GlobalSecondaryIndex>();
        for (Index index : indexes) {
            attributes.add(index.partitionKey());
            if (index.sortKey() != null) {
                attributes.add(index.sortKey());
            }
            secondary.add(GlobalSecondaryIndex.builder()
                    .indexName(index.name())
                    .keySchema(keys(index.partitionKey(), index.sortKey()))
                    .projection(projection -> projection.projectionType(ProjectionType.ALL))
                    .build());
        }
        var request = CreateTableRequest.builder()
                .tableName(name)
                .billingMode(BillingMode.PAY_PER_REQUEST)
                .keySchema(keys(key, null))
                .attributeDefinitions(attributes.stream()
                        .map(attribute -> AttributeDefinition.builder()
                                .attributeName(attribute)
                                .attributeType(ScalarAttributeType.S)
                                .build())
                        .toList());
        if (!secondary.isEmpty()) {
            request.globalSecondaryIndexes(secondary);
        }
        return request.build();
    }

    private static List<KeySchemaElement> keys(String partitionKey, String sortKey) {
        var keys = new ArrayList<KeySchemaElement>();
        keys.add(KeySchemaElement.builder().attributeName(partitionKey).keyType(KeyType.HASH).build());
        if (sortKey != null) {
            keys.add(KeySchemaElement.builder().attributeName(sortKey).keyType(KeyType.RANGE).build());
        }
        return keys;
    }
}
