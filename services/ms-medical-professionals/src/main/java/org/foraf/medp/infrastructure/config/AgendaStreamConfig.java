package org.foraf.medp.infrastructure.config;

import org.foraf.medp.infrastructure.stream.AgendaUpdateSubscriber;
import org.foraf.medp.infrastructure.stream.RedisAgendaUpdateNotifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Subscribes this instance to the agenda updates channel and enables the stream heartbeat. */
@Configuration
@EnableScheduling
public class AgendaStreamConfig {

    @Bean
    RedisMessageListenerContainer agendaUpdatesListenerContainer(RedisConnectionFactory connectionFactory,
                                                                 AgendaUpdateSubscriber subscriber) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        container.addMessageListener(subscriber, new ChannelTopic(RedisAgendaUpdateNotifier.CHANNEL));
        return container;
    }
}
