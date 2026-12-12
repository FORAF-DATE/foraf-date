package org.foraf.srvc.infrastructure.adapter.in.messaging;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.UUID;
import org.foraf.srvc.domain.port.in.SpecialistChangeUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.Exchange;
import org.springframework.amqp.rabbit.annotation.Queue;
import org.springframework.amqp.rabbit.annotation.QueueBinding;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * Listens to MS-Medical-Professionals for the changes that make cached compatibility lists stale: a specialist's
 * status or its set of specialties. A message that cannot be read is dropped, not redelivered.
 */
@Component
public class SpecialistEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(SpecialistEventConsumer.class);

    private final SpecialistChangeUseCase changes;

    public SpecialistEventConsumer(SpecialistChangeUseCase changes) {
        this.changes = changes;
    }

    @RabbitListener(bindings = @QueueBinding(
            value = @Queue(name = "${srvc.messaging.medp-events-queue}", durable = "true"),
            exchange = @Exchange(name = "${srvc.messaging.medp-exchange}", type = "topic", durable = "true"),
            key = {"medp.specialist.status.changed", "medp.specialist.specialties.changed"}))
    void onSpecialistChanged(SpecialistEvent event) {
        if (event.specialistId() == null) {
            log.warn("Ignoring a specialist event without a specialist id");
            return;
        }
        changes.onSpecialistChanged(event.specialistId());
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record SpecialistEvent(UUID specialistId) {
    }
}
