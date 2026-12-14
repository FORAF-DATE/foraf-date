package org.foraf.srvc.infrastructure.config;

import org.foraf.srvc.infrastructure.adapter.in.stream.PriceStreamHub;
import org.foraf.srvc.infrastructure.adapter.in.stream.PriceUpdateSubscriber;
import org.foraf.srvc.infrastructure.adapter.out.stream.RedisPriceUpdateNotifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Wires the live catalog stream: this instance listens to the Redis channels and sends heartbeats. */
@Configuration
@EnableScheduling
public class PriceStreamConfig {

    @Bean
    RedisMessageListenerContainer priceUpdatesListenerContainer(RedisConnectionFactory connectionFactory,
                                                                PriceUpdateSubscriber subscriber,
                                                                PriceStreamHub hub) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        container.addMessageListener(subscriber, new ChannelTopic(RedisPriceUpdateNotifier.CHANNEL));
        container.addMessageListener((message, pattern) -> hub.broadcastServicesChanged(),
                new ChannelTopic(RedisPriceUpdateNotifier.SERVICES_CHANNEL));
        return container;
    }
}
