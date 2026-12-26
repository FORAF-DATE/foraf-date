package org.foraf.appt.infrastructure.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/** Kafka topic the service publishes its appointment events to. */
@Configuration
public class MessagingConfig {

    public static final String APPOINTMENT_EVENTS_TOPIC = "appointments.events";

    @Bean
    NewTopic appointmentEventsTopic() {
        return TopicBuilder.name(APPOINTMENT_EVENTS_TOPIC).partitions(1).replicas(1).build();
    }
}
