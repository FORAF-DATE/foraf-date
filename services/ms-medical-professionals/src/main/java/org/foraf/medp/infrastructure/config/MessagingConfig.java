package org.foraf.medp.infrastructure.config;

import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.Jackson2JavaTypeMapper;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** RabbitMQ: the exchange of this service's domain events and the reading of the catalog's. */
@Configuration
public class MessagingConfig {

    @Bean
    TopicExchange medpEventsExchange(@Value("${medp.messaging.exchange}") String exchangeName) {
        return new TopicExchange(exchangeName, true, false);
    }

    /** Reads the catalog's JSON into the type of the listener, whatever class name the publisher recorded. */
    @Bean
    MessageConverter catalogEventConverter() {
        Jackson2JsonMessageConverter converter = new Jackson2JsonMessageConverter();
        converter.setTypePrecedence(Jackson2JavaTypeMapper.TypePrecedence.INFERRED);
        return converter;
    }
}
