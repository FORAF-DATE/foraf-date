package org.foraf.pay.adapter.out.dynamodb;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.ResourceInUseException;

/**
 * Creates the missing tables on a local database, before the scheduled jobs and listeners start. In AWS they are
 * provisioned with the infrastructure.
 */
@Component
@ConditionalOnProperty(name = "pay.dynamodb.create-tables", havingValue = "true")
class LocalTableCreator implements SmartInitializingSingleton {

    private static final Logger log = LoggerFactory.getLogger(LocalTableCreator.class);

    private final DynamoDbClient dynamoDb;

    LocalTableCreator(DynamoDbClient dynamoDb) {
        this.dynamoDb = dynamoDb;
    }

    @Override
    public void afterSingletonsInstantiated() {
        PaymentTables.ALL.forEach(table -> {
            try {
                dynamoDb.createTable(table);
                dynamoDb.waiter().waitUntilTableExists(request -> request.tableName(table.tableName()));
                if (PaymentTables.TTL_TABLE.equals(table.tableName())) {
                    dynamoDb.updateTimeToLive(request -> request.tableName(table.tableName())
                            .timeToLiveSpecification(ttl -> ttl.attributeName(PaymentTables.TTL_ATTRIBUTE)
                                    .enabled(true)));
                }
                log.info("Table {} created", table.tableName());
            } catch (ResourceInUseException alreadyThere) {
                log.debug("Table {} already exists", table.tableName());
            }
        });
    }
}
