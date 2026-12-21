package org.foraf.srvc.infrastructure.adapter.out.cache;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.foraf.srvc.domain.model.SpecialistSummary;
import org.foraf.srvc.domain.port.out.CatalogCache;
import org.foraf.srvc.domain.port.out.CompatibilityCache;
import org.foraf.srvc.infrastructure.config.CatalogCacheProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * The catalog's Redis keys. Compatibility lists live for the configured time-to-live. A Redis outage is logged
 * and never fails the caller: reads become misses, and writes and evictions are skipped.
 */
@Component
public class RedisCatalogCache implements CatalogCache, CompatibilityCache {

    static final String SERVICE_SPECIALISTS_KEY = "catalog:service:%s:specialists";
    private static final String ALL_SERVICE_SPECIALISTS = "catalog:service:*:specialists";

    private static final Logger log = LoggerFactory.getLogger(RedisCatalogCache.class);

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final CatalogCacheProperties properties;

    public RedisCatalogCache(StringRedisTemplate redis, ObjectMapper objectMapper, CatalogCacheProperties properties) {
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    /** A service change drops the cached specialists of that service. */
    @Override
    public void evictService(UUID serviceId) {
        try {
            redis.delete(SERVICE_SPECIALISTS_KEY.formatted(serviceId));
        } catch (DataAccessException exception) {
            log.warn("Could not evict the catalog cache for service {}", serviceId, exception);
        }
    }

    @Override
    public Optional<List<SpecialistSummary>> findSpecialistsForService(UUID serviceId) {
        return read(SERVICE_SPECIALISTS_KEY.formatted(serviceId), new TypeReference<>() { });
    }

    @Override
    public void saveSpecialistsForService(UUID serviceId, List<SpecialistSummary> specialists) {
        write(SERVICE_SPECIALISTS_KEY.formatted(serviceId), specialists);
    }

    /** A specialist's change can affect any service's list, because the old specialties are not in the event. */
    @Override
    public void evictSpecialist(UUID specialistId) {
        try {
            deleteMatching(ALL_SERVICE_SPECIALISTS);
        } catch (DataAccessException exception) {
            log.warn("Could not evict the compatibility cache for specialist {}", specialistId, exception);
        }
    }

    private <T> Optional<T> read(String key, TypeReference<T> type) {
        try {
            String json = redis.opsForValue().get(key);
            return json == null ? Optional.empty() : Optional.of(objectMapper.readValue(json, type));
        } catch (DataAccessException | JsonProcessingException exception) {
            log.warn("Could not read {} from the cache; treating it as a miss", key, exception);
            return Optional.empty();
        }
    }

    private void write(String key, Object value) {
        try {
            redis.opsForValue().set(key, objectMapper.writeValueAsString(value), properties.compatibilityTtl());
        } catch (DataAccessException | JsonProcessingException exception) {
            log.warn("Could not write {} to the cache", key, exception);
        }
    }

    private void deleteMatching(String pattern) {
        List<String> keys = new ArrayList<>();
        try (Cursor<String> cursor = redis.scan(ScanOptions.scanOptions().match(pattern).count(200).build())) {
            cursor.forEachRemaining(keys::add);
        }
        if (!keys.isEmpty()) {
            redis.delete(keys);
        }
    }
}
