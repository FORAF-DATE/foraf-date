package org.foraf.srvc.infrastructure.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Redis time-to-live values for the catalog read models (see {@code srvc.cache} in application.yml). */
@ConfigurationProperties(prefix = "srvc.cache")
public record CatalogCacheProperties(Duration catalogTtl, Duration compatibilityTtl) {
}
