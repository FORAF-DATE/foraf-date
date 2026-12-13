package org.foraf.srvc.infrastructure.adapter.in.stream;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import org.foraf.srvc.domain.model.PriceUpdate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.stereotype.Component;

/** Receives the announced price updates from Redis and hands them to the connections of this instance. */
@Component
public class PriceUpdateSubscriber implements MessageListener {

    private static final Logger log = LoggerFactory.getLogger(PriceUpdateSubscriber.class);

    private final PriceStreamHub hub;
    private final ObjectMapper objectMapper;

    public PriceUpdateSubscriber(PriceStreamHub hub, ObjectMapper objectMapper) {
        this.hub = hub;
        this.objectMapper = objectMapper;
    }

    @Override
    public void onMessage(Message message, byte[] pattern) {
        try {
            hub.broadcast(objectMapper.readValue(message.getBody(), PriceUpdate.class));
        } catch (IOException | RuntimeException failure) {
            log.warn("Ignoring an unreadable price update", failure);
        }
    }
}
