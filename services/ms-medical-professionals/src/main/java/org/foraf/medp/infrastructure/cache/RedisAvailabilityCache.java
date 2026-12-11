package org.foraf.medp.infrastructure.cache;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.foraf.medp.application.port.AvailabilityCache;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/** Evicts the {@code medp:slots:{specialistId}:*} entries; a Redis outage never fails the caller. */
@Component
public class RedisAvailabilityCache implements AvailabilityCache {

    private static final Logger log = LoggerFactory.getLogger(RedisAvailabilityCache.class);
    private static final String SLOTS_KEY_PATTERN = "medp:slots:%s:*";

    private final StringRedisTemplate redis;

    public RedisAvailabilityCache(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public void evictSpecialist(UUID specialistId) {
        ScanOptions options = ScanOptions.scanOptions().match(SLOTS_KEY_PATTERN.formatted(specialistId)).count(100).build();
        try (Cursor<String> cursor = redis.scan(options)) {
            List<String> keys = new ArrayList<>();
            cursor.forEachRemaining(keys::add);
            if (!keys.isEmpty()) {
                redis.delete(keys);
            }
        } catch (DataAccessException ex) {
            log.warn("Could not evict availability cache for specialist {}", specialistId, ex);
        }
    }
}
