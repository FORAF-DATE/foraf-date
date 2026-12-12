package org.foraf.medp.infrastructure.stream;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.foraf.medp.application.port.AgendaUpdateNotifier;
import org.foraf.medp.domain.AgendaUpdate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Publishes agenda updates on the {@code medp:agenda-updates} Redis channel. Every instance listens to it, so a
 * client receives the update whichever instance handled the change; a Redis outage only loses the live update.
 */
@Component
public class RedisAgendaUpdateNotifier implements AgendaUpdateNotifier {

    public static final String CHANNEL = "medp:agenda-updates";

    private static final Logger log = LoggerFactory.getLogger(RedisAgendaUpdateNotifier.class);

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    public RedisAgendaUpdateNotifier(StringRedisTemplate redis, ObjectMapper objectMapper) {
        this.redis = redis;
        this.objectMapper = objectMapper;
    }

    @Override
    public void notifyUpdate(AgendaUpdate update) {
        try {
            redis.convertAndSend(CHANNEL, objectMapper.writeValueAsString(update));
        } catch (JsonProcessingException | RuntimeException failure) {
            log.warn("Could not announce the {} update of specialist {}", update.type(), update.specialistId(),
                    failure);
        }
    }
}
