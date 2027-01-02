package org.foraf.pay.adapter.out.dynamodb;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;

/** Two instances of the service share the same DynamoDB: a job is run by one of them at a time. */
class DynamoJobLockIntegrationTest {

    private static final GenericContainer<?> DYNAMODB =
            new GenericContainer<>("amazon/dynamodb-local:2.6.1").withExposedPorts(8000);

    private static DynamoDbClient client;

    @BeforeAll
    static void start() {
        DYNAMODB.start();
        client = DynamoDbClient.builder()
                .endpointOverride(URI.create("http://" + DYNAMODB.getHost() + ":" + DYNAMODB.getMappedPort(8000)))
                .region(Region.US_EAST_1)
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test")))
                .build();
        PaymentTables.ALL.forEach(client::createTable);
    }

    @AfterAll
    static void stop() {
        client.close();
        DYNAMODB.stop();
    }

    private final DynamoJobLock first = new DynamoJobLock(client);
    private final DynamoJobLock second = new DynamoJobLock(client);
    private final List<String> runs = new ArrayList<>();

    @Test
    void oneInstanceRunsAJobAtATime() {
        first.runAlone("one-at-a-time", () -> {
            second.runAlone("one-at-a-time", () -> runs.add("second"));
            runs.add("first");
        });
        second.runAlone("one-at-a-time", () -> runs.add("second, afterwards"));

        assertEquals(List.of("first", "second, afterwards"), runs);
    }

    @Test
    void theLeaseOfAStoppedInstanceRunsOut() {
        DynamoJobLock later = new DynamoJobLock(client,
                Clock.offset(Clock.systemUTC(), Duration.ofMinutes(3)));

        first.runAlone("stopped", () -> later.runAlone("stopped", () -> runs.add("taken over")));

        assertEquals(List.of("taken over"), runs);
    }
}
