package org.foraf.medp.infrastructure.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Connection settings for MS-ServiceCatalog and how long its last answer about a service is reused when it is
 * unreachable; its Resilience4j policies use the instance name `serviceCatalog`.
 */
@ConfigurationProperties(prefix = "medp.service-catalog")
public record ServiceCatalogProperties(String baseUrl, String grpcAddress, Duration connectTimeout, Duration readTimeout,
                                       Duration fallbackTtl) {
}
