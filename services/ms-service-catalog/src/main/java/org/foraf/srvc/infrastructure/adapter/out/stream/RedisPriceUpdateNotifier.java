package org.foraf.srvc.infrastructure.adapter.out.stream;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.foraf.srvc.domain.model.PriceUpdate;
import org.foraf.srvc.domain.port.out.PriceUpdateNotifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Publishes price updates on the {@code srvc:price-updates} Redis channel. Every instance listens to it, so a
 * client receives the update whichever instance handled the change.
 */
@Component
public class RedisPriceUpdateNotifier implements PriceUpdateNotifier {

    public static final String CHANNEL = "srvc:price-updates";
    public static final String SERVICES_CHANNEL = "srvc:service-updates";

    private static final Logger log = LoggerFactory.getLogger(RedisPriceUpdateNotifier.class);

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    public RedisPriceUpdateNotifier(StringRedisTemplate redis, ObjectMapper objectMapper) {
        this.redis = redis;
        this.objectMapper = objectMapper;
    }

    @Override
    public void notifyUpdate(PriceUpdate update) {
        try {
            redis.convertAndSend(CHANNEL, objectMapper.writeValueAsString(update));
        } catch (JsonProcessingException | RuntimeException failure) {
            log.warn("Could not announce the price update", failure);
        }
    }

    @Override
    public void notifyServicesChanged() {
        try {
            redis.convertAndSend(SERVICES_CHANNEL, "{}");
        } catch (RuntimeException failure) {
            log.warn("Could not announce the service change", failure);
        }
    }
}
