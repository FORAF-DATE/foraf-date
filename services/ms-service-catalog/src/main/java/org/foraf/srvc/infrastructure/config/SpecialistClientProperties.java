package org.foraf.srvc.infrastructure.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Connection settings for MS-Medical-Professionals; its Resilience4j policies use the instance name
 * {@code specialistClient}.
 */
@ConfigurationProperties(prefix = "srvc.medp")
public record SpecialistClientProperties(String baseUrl, Duration connectTimeout, Duration readTimeout) {
}
