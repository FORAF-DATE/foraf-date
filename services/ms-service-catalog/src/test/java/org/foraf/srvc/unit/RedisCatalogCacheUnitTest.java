package org.foraf.srvc.unit;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.UUID;
import org.foraf.srvc.infrastructure.adapter.out.cache.RedisCatalogCache;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

/** The cache only speeds up reads: when Redis fails or holds garbage, the service must keep answering. */
class RedisCatalogCacheUnitTest {

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final RedisCatalogCache cache = new RedisCatalogCache(redis, new ObjectMapper(), null);
    private final UUID id = UUID.randomUUID();

    @Test
    void treatsAnUnreachableRedisAsAMissAndIgnoresWritesAndEvictions() {
        RedisConnectionFailureException down = new RedisConnectionFailureException("down");
        when(redis.opsForValue()).thenThrow(down);
        when(redis.delete(anyString())).thenThrow(down);
        when(redis.delete(anyCollection())).thenThrow(down);
        when(redis.scan(any(ScanOptions.class))).thenThrow(down);

        assertTrue(cache.findSpecialistsForService(id).isEmpty());
        assertTrue(cache.findServiceIdsForSpecialist(id).isEmpty());
        assertDoesNotThrow(() -> cache.saveSpecialistsForService(id, List.of()));
        assertDoesNotThrow(() -> cache.saveServiceIdsForSpecialist(id, List.of()));
        assertDoesNotThrow(() -> cache.evictService(id));
        assertDoesNotThrow(cache::evictPrices);
        assertDoesNotThrow(() -> cache.evictSpecialist(id));
    }

    @Test
    @SuppressWarnings("unchecked")
    void treatsAnUnreadableEntryAsAMiss() {
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.get(anyString())).thenReturn("not json");

        assertTrue(cache.findSpecialistsForService(id).isEmpty());
        assertTrue(cache.findServiceIdsForSpecialist(id).isEmpty());
    }
}
