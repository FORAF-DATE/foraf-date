package org.foraf.pay.adapter.out.dynamodb;

import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.foraf.pay.application.port.JobLock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.ConditionalCheckFailedException;

/** A lease in DynamoDB: a conditional write takes it, and it ends by itself if its instance stops. */
@Component
class DynamoJobLock implements JobLock {

    private static final String TABLE = "job_locks";
    private static final Duration LEASE = Duration.ofMinutes(2);

    private final DynamoDbClient dynamoDb;
    private final Clock clock;
    private final String owner = UUID.randomUUID().toString();

    @Autowired
    DynamoJobLock(DynamoDbClient dynamoDb) {
        this(dynamoDb, Clock.systemUTC());
    }

    DynamoJobLock(DynamoDbClient dynamoDb, Clock clock) {
        this.dynamoDb = dynamoDb;
        this.clock = clock;
    }

    @Override
    public void runAlone(String job, Runnable work) {
        if (!take(job)) {
            return;
        }
        try {
            work.run();
        } finally {
            release(job);
        }
    }

    private boolean take(String job) {
        long now = clock.instant().getEpochSecond();
        try {
            dynamoDb.putItem(request -> request.tableName(TABLE)
                    .item(Map.of("job", text(job), "owner", text(owner), "until", number(now + LEASE.toSeconds())))
                    .conditionExpression("attribute_not_exists(#job) OR #until < :now")
                    .expressionAttributeNames(Map.of("#job", "job", "#until", "until"))
                    .expressionAttributeValues(Map.of(":now", number(now))));
            return true;
        } catch (ConditionalCheckFailedException busy) {
            return false;
        }
    }

    /** Only its own lease: one that ran out may already belong to another instance. */
    private void release(String job) {
        try {
            dynamoDb.deleteItem(request -> request.tableName(TABLE)
                    .key(Map.of("job", text(job)))
                    .conditionExpression("#owner = :owner")
                    .expressionAttributeNames(Map.of("#owner", "owner"))
                    .expressionAttributeValues(Map.of(":owner", text(owner))));
        } catch (ConditionalCheckFailedException taken) {
            // The other instance keeps it.
        }
    }

    private static AttributeValue text(String value) {
        return AttributeValue.fromS(value);
    }

    private static AttributeValue number(long value) {
        return AttributeValue.fromN(Long.toString(value));
    }
}
