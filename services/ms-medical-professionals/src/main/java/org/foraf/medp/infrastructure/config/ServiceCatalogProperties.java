package org.foraf.medp.infrastructure.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Connection settings for MS-ServiceCatalog; its Resilience4j policies use the instance name `serviceCatalog`. */
@ConfigurationProperties(prefix = "medp.service-catalog")
public record ServiceCatalogProperties(String baseUrl) {
}
