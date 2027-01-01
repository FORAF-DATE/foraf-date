package org.foraf.cord.adapter.storage;

import java.net.URI;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

/** An endpoint is set only for the local emulator; in AWS the region and the task credentials are enough. */
@Configuration
class S3Config {

    @Bean
    S3Client s3Client(@Value("${cord.s3.region}") String region, @Value("${cord.s3.endpoint}") String endpoint) {
        var builder = S3Client.builder().region(Region.of(region)).credentialsProvider(credentials(endpoint));
        if (!endpoint.isBlank()) {
            builder.endpointOverride(URI.create(endpoint)).forcePathStyle(true);
        }
        return builder.build();
    }

    /** Links are opened by the clients, which may reach the storage by another address. */
    @Bean
    S3Presigner s3Presigner(@Value("${cord.s3.region}") String region,
                            @Value("${cord.s3.public-endpoint}") String publicEndpoint) {
        var builder = S3Presigner.builder().region(Region.of(region)).credentialsProvider(credentials(publicEndpoint));
        if (!publicEndpoint.isBlank()) {
            builder.endpointOverride(URI.create(publicEndpoint))
                    .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build());
        }
        return builder.build();
    }

    private static AwsCredentialsProvider credentials(String endpoint) {
        return endpoint.isBlank() ? DefaultCredentialsProvider.create()
                : StaticCredentialsProvider.create(AwsBasicCredentials.create("local", "local"));
    }
}
