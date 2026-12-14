package org.foraf.medp.infrastructure.cache;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.foraf.medp.application.port.AvailabilityCache;
import org.foraf.medp.domain.AvailableSlot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Caches the slots of a query under {@code medp:slots:{specialistId}:{serviceId}:{from}:{to}} for ten minutes and
 * evicts every entry of a specialist or of a service; a Redis outage, or an entry that cannot be
 * read, is a miss and never fails the caller.
 */
@Component
public class RedisAvailabilityCache implements AvailabilityCache {

    private static final Logger log = LoggerFactory.getLogger(RedisAvailabilityCache.class);
    private static final String SLOTS_KEY = "medp:slots:%s:%s:%s:%s";
    private static final String SPECIALIST_PATTERN = "medp:slots:%s:*";
    private static final String SERVICE_PATTERN = "medp:slots:*:%s:*";
    private static final Duration SLOTS_TTL = Duration.ofMinutes(10);

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    public RedisAvailabilityCache(StringRedisTemplate redis, ObjectMapper objectMapper) {
        this.redis = redis;
        this.objectMapper = objectMapper;
    }

    @Override
    public Optional<List<AvailableSlot>> findSlots(UUID specialistId, UUID serviceId, LocalDate from, LocalDate to) {
        String key = SLOTS_KEY.formatted(specialistId, serviceId, from, to);
        try {
            String json = redis.opsForValue().get(key);
            return json == null ? Optional.empty()
                    : Optional.of(objectMapper.readValue(json, new TypeReference<List<AvailableSlot>>() { }));
        } catch (DataAccessException | JsonProcessingException ex) {
            log.warn("Could not read the cached slots {}", key, ex);
            return Optional.empty();
        }
    }

    @Override
    public void putSlots(UUID specialistId, UUID serviceId, LocalDate from, LocalDate to,
                         List<AvailableSlot> slots) {
        String key = SLOTS_KEY.formatted(specialistId, serviceId, from, to);
        try {
            redis.opsForValue().set(key, objectMapper.writeValueAsString(slots), SLOTS_TTL);
        } catch (DataAccessException | JsonProcessingException ex) {
            log.warn("Could not cache the slots {}", key, ex);
        }
    }

    @Override
    public void evictSpecialist(UUID specialistId) {
        evict(SPECIALIST_PATTERN.formatted(specialistId));
    }

    @Override
    public void evictService(UUID serviceId) {
        evict(SERVICE_PATTERN.formatted(serviceId));
    }

    private void evict(String pattern) {
        ScanOptions options = ScanOptions.scanOptions().match(pattern).count(100).build();
        try (Cursor<String> cursor = redis.scan(options)) {
            List<String> keys = new ArrayList<>();
            cursor.forEachRemaining(keys::add);
            if (!keys.isEmpty()) {
                redis.delete(keys);
            }
        } catch (DataAccessException ex) {
            log.warn("Could not evict the cached slots {}", pattern, ex);
        }
    }
}
