package org.foraf.srvc.infrastructure.adapter.out.cache;

import java.util.List;
import java.util.UUID;
import org.foraf.srvc.domain.port.out.CatalogCache;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/** Evicts the catalog Redis keys; a Redis outage is logged and never fails the caller. */
@Component
public class RedisCatalogCache implements CatalogCache {

    static final String ACTIVE_SERVICES_KEY = "catalog:services:active:all";
    static final String SERVICE_KEY = "catalog:service:%s";

    private static final Logger log = LoggerFactory.getLogger(RedisCatalogCache.class);

    private final StringRedisTemplate redis;

    public RedisCatalogCache(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public void evictService(UUID serviceId) {
        try {
            redis.delete(List.of(ACTIVE_SERVICES_KEY, SERVICE_KEY.formatted(serviceId)));
        } catch (DataAccessException exception) {
            log.warn("Could not evict the catalog cache for service {}", serviceId, exception);
        }
    }
}
