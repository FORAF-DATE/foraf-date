package org.foraf.pay.config;

import java.net.URI;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;

/** Credentials and region come from the environment; the endpoint is set only to use DynamoDB Local. */
@Configuration
class DynamoDbConfig {

    @Bean
    DynamoDbClient dynamoDbClient(@Value("${pay.dynamodb.endpoint:}") String endpoint) {
        var builder = DynamoDbClient.builder();
        if (!endpoint.isBlank()) {
            builder.endpointOverride(URI.create(endpoint));
        }
        return builder.build();
    }
}
