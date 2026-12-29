package org.foraf.pay.config;

import java.net.URI;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.services.s3.S3Client;

/** The endpoint is set only to use the local emulator. */
@Configuration
class S3Config {

    @Bean
    S3Client s3Client(@Value("${pay.s3.endpoint:}") String endpoint) {
        var builder = S3Client.builder();
        if (!endpoint.isBlank()) {
            builder.endpointOverride(URI.create(endpoint)).forcePathStyle(true);
        }
        return builder.build();
    }
}
