package org.foraf.pay.adapter.out.messaging;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.foraf.pay.application.port.JobLock;
import org.foraf.pay.application.port.EventOutbox;
import org.foraf.pay.config.MessagingConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Sends the waiting events to Kafka. One that cannot be sent stays, and so do the ones after it. */
@Component
class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);

    private final EventOutbox outbox;
    private final KafkaTemplate<String, String> kafka;
    private final JobLock lock;

    OutboxPublisher(EventOutbox outbox, KafkaTemplate<String, String> kafka, JobLock lock) {
        this.outbox = outbox;
        this.kafka = kafka;
        this.lock = lock;
    }

    @Scheduled(fixedDelayString = "${pay.outbox-interval}")
    void publish() {
        lock.runAlone("outbox", this::publishPending);
    }

    private void publishPending() {
        for (EventOutbox.Pending event : outbox.pending()) {
            try {
                kafka.send(MessagingConfig.PAYMENT_EVENTS_TOPIC, event.key(), event.payload())
                        .get(10, TimeUnit.SECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return;
            } catch (ExecutionException | TimeoutException | KafkaException failure) {
                log.warn("Event {} waits in the outbox: {}", event.eventId(), failure.toString());
                return;
            }
            outbox.published(event.eventId());
        }
    }
}
