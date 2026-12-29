package org.foraf.pay.adapter.out.dynamodb;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.foraf.pay.application.port.ReceiptRepository;
import org.foraf.pay.domain.Movement;
import org.foraf.pay.domain.Receipt;
import org.springframework.stereotype.Repository;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.ConditionalCheckFailedException;
import software.amazon.awssdk.services.dynamodb.model.ReturnValue;

@Repository
class DynamoReceiptRepository implements ReceiptRepository {

    /** The item of {@code receipts} that counts the numbers given out. */
    private static final String COUNTER = "last-number";

    private final DynamoDbClient dynamoDb;

    DynamoReceiptRepository(DynamoDbClient dynamoDb) {
        this.dynamoDb = dynamoDb;
    }

    @Override
    public List<Missing> missing() {
        // Saved receipts are deleted from here, so the table only holds what is waiting.
        return dynamoDb.scanPaginator(request -> request.tableName("pending_receipts").consistentRead(true))
                .items().stream()
                .map(item -> new Missing(UUID.fromString(item.get("paymentId").s()),
                        Movement.Type.valueOf(item.get("type").s())))
                .toList();
    }

    @Override
    public long nextNumber() {
        return Long.parseLong(dynamoDb.updateItem(request -> request.tableName("receipts")
                        .key(Map.of("receiptId", text(COUNTER)))
                        .updateExpression("ADD issued :one")
                        .expressionAttributeValues(Map.of(":one", AttributeValue.fromN("1")))
                        .returnValues(ReturnValue.UPDATED_NEW))
                .attributes().get("issued").n());
    }

    @Override
    public Receipt keep(Receipt receipt) {
        try {
            dynamoDb.putItem(request -> request.tableName("receipts")
                    .item(Map.of("receiptId", text(receipt.id()),
                            "paymentId", text(receipt.paymentId().toString()),
                            "type", text(receipt.type().name()),
                            "receiptNumber", text(receipt.number()),
                            "verificationCode", text(receipt.verificationCode()),
                            "issuedAt", text(receipt.issuedAt().toString()),
                            "document", text(receipt.document())))
                    .conditionExpression("attribute_not_exists(receiptId)"));
            return receipt;
        } catch (ConditionalCheckFailedException alreadyIssued) {
            return find(receipt.id()).orElseThrow();
        }
    }

    @Override
    public void saved(Receipt receipt) {
        dynamoDb.deleteItem(request -> request.tableName("pending_receipts")
                .key(Map.of("receiptId", text(receipt.id()))));
    }

    @Override
    public Optional<Receipt> find(String receiptId) {
        Map<String, AttributeValue> item = dynamoDb.getItem(request -> request.tableName("receipts")
                .key(Map.of("receiptId", text(receiptId)))
                .consistentRead(true)).item();
        return item.isEmpty() ? Optional.empty() : Optional.of(receipt(item));
    }

    @Override
    public Optional<Receipt> findByCode(String verificationCode) {
        return dynamoDb.query(request -> request.tableName("receipts")
                        .indexName("byVerificationCode")
                        .keyConditionExpression("verificationCode = :code")
                        .expressionAttributeValues(Map.of(":code", text(verificationCode))))
                .items().stream()
                .findFirst()
                .map(DynamoReceiptRepository::receipt);
    }

    private static Receipt receipt(Map<String, AttributeValue> item) {
        return new Receipt(item.get("receiptId").s(),
                UUID.fromString(item.get("paymentId").s()),
                Movement.Type.valueOf(item.get("type").s()),
                item.get("receiptNumber").s(),
                item.get("verificationCode").s(),
                Instant.parse(item.get("issuedAt").s()),
                item.get("document").s());
    }

    private static AttributeValue text(String value) {
        return AttributeValue.fromS(value);
    }
}
