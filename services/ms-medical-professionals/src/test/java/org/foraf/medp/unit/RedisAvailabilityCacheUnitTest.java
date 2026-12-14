package org.foraf.medp.unit;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.foraf.medp.infrastructure.cache.RedisAvailabilityCache;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

/** The cache only speeds up slot queries: when Redis fails or holds garbage, the service must keep answering. */
class RedisAvailabilityCacheUnitTest {

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final RedisAvailabilityCache cache = new RedisAvailabilityCache(redis, new ObjectMapper());
    private final UUID specialist = UUID.randomUUID();
    private final UUID service = UUID.randomUUID();
    private final LocalDate day = LocalDate.of(2030, 1, 7);

    @Test
    void treatsAnUnreachableRedisAsAMissAndIgnoresWritesAndEvictions() {
        RedisConnectionFailureException down = new RedisConnectionFailureException("down");
        when(redis.opsForValue()).thenThrow(down);
        when(redis.scan(any(ScanOptions.class))).thenThrow(down);

        assertTrue(cache.findSlots(specialist, service, day, day).isEmpty());
        assertDoesNotThrow(() -> cache.putSlots(specialist, service, day, day, List.of()));
        assertDoesNotThrow(() -> cache.evictSpecialist(specialist));
        assertDoesNotThrow(() -> cache.evictService(service));
    }

    @Test
    @SuppressWarnings("unchecked")
    void treatsAnUnreadableEntryAsAMiss() {
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.get(anyString())).thenReturn("not json");

        assertTrue(cache.findSlots(specialist, service, day, day).isEmpty());
    }
}
