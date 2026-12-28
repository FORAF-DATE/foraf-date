package org.foraf.pay.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

/** The Kafka topic of the payment events and the RabbitMQ queues of the refunds. */
@Configuration
public class MessagingConfig {

    public static final String PAYMENT_EVENTS_TOPIC = "payments.events";
    public static final String REFUND_QUEUE = "payments.refunds";
    public static final String REFUND_DEAD_LETTER_QUEUE = "payments.refunds.dlq";

    @Bean
    NewTopic paymentEventsTopic() {
        return TopicBuilder.name(PAYMENT_EVENTS_TOPIC).partitions(1).replicas(1).build();
    }

    /** A consumed event is never skipped: while it cannot be applied, it is tried again. */
    @Bean
    DefaultErrorHandler kafkaErrorHandler() {
        return new DefaultErrorHandler(new FixedBackOff(5000, FixedBackOff.UNLIMITED_ATTEMPTS));
    }

    /** A refund that still fails after its attempts is kept in the dead letter queue. */
    @Bean
    Queue refundQueue() {
        return QueueBuilder.durable(REFUND_QUEUE)
                .deadLetterExchange("")
                .deadLetterRoutingKey(REFUND_DEAD_LETTER_QUEUE)
                .build();
    }

    @Bean
    Queue refundDeadLetterQueue() {
        return QueueBuilder.durable(REFUND_DEAD_LETTER_QUEUE).build();
    }
}
