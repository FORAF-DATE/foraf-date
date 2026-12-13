package org.foraf.srvc.infrastructure.config;

import org.foraf.srvc.infrastructure.adapter.in.stream.PriceUpdateSubscriber;
import org.foraf.srvc.infrastructure.adapter.out.stream.RedisPriceUpdateNotifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Wires the live price stream: this instance listens to the Redis channel and sends heartbeats. */
@Configuration
@EnableScheduling
public class PriceStreamConfig {

    @Bean
    RedisMessageListenerContainer priceUpdatesListenerContainer(RedisConnectionFactory connectionFactory,
                                                                PriceUpdateSubscriber subscriber) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        container.addMessageListener(subscriber, new ChannelTopic(RedisPriceUpdateNotifier.CHANNEL));
        return container;
    }
}
