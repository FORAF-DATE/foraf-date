package org.foraf.medp.infrastructure.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Connection settings for MS-ServiceCatalog and how long its last answer about a service is reused when it is
 * unreachable; its Resilience4j policies use the instance name `serviceCatalog`. The gRPC channel uses TLS when
 * {@code grpcCaCertificateB64} (the Base64 PEM certificate to trust) is set, and then checks the name
 * {@code grpcAuthority} in it; without a certificate it is plain text, as in local Docker Compose.
 */
@ConfigurationProperties(prefix = "medp.service-catalog")
public record ServiceCatalogProperties(String baseUrl, String grpcAddress, String grpcCaCertificateB64,
                                       String grpcAuthority, Duration connectTimeout, Duration readTimeout,
                                       Duration fallbackTtl) {
}
