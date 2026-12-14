package org.foraf.medp.infrastructure.messaging;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.UUID;
import org.foraf.medp.application.port.AvailabilityCache;
import org.foraf.medp.application.port.ServiceCatalog;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.ExchangeTypes;
import org.springframework.amqp.rabbit.annotation.Exchange;
import org.springframework.amqp.rabbit.annotation.Queue;
import org.springframework.amqp.rabbit.annotation.QueueBinding;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * Drops what is cached about a service that MS-ServiceCatalog edited, activated or deactivated. The cached slots are
 * shared by every instance, so one durable queue is enough and nothing is lost while the service is down. The last
 * known service data lives in each instance's memory, so every instance also listens on a queue of its own.
 */
@Component
public class CatalogServiceEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(CatalogServiceEventConsumer.class);
    private static final String UPDATED = "catalog.service.updated";
    private static final String STATUS_CHANGED = "catalog.service.status-changed";

    private final AvailabilityCache availabilityCache;
    private final ServiceCatalog catalog;

    public CatalogServiceEventConsumer(AvailabilityCache availabilityCache, ServiceCatalog catalog) {
        this.availabilityCache = availabilityCache;
        this.catalog = catalog;
    }

    @RabbitListener(bindings = @QueueBinding(
            value = @Queue(name = "${medp.messaging.catalog-events-queue}", durable = "true"),
            exchange = @Exchange(name = "${medp.messaging.catalog-exchange}", type = ExchangeTypes.TOPIC, durable = "true"),
            key = {UPDATED, STATUS_CHANGED}), messageConverter = "catalogEventConverter")
    void evictSharedSlots(ServiceEvent event) {
        UUID serviceId = serviceIdOf(event);
        if (serviceId != null) {
            // Forgotten first, so the slots computed right after the eviction cannot use the old data.
            catalog.forget(serviceId);
            availabilityCache.evictService(serviceId);
        }
    }

    @RabbitListener(bindings = @QueueBinding(
            value = @Queue,
            exchange = @Exchange(name = "${medp.messaging.catalog-exchange}", type = ExchangeTypes.TOPIC, durable = "true"),
            key = {UPDATED, STATUS_CHANGED}), messageConverter = "catalogEventConverter")
    void forgetLocalData(ServiceEvent event) {
        UUID serviceId = serviceIdOf(event);
        if (serviceId != null) {
            catalog.forget(serviceId);
        }
    }

    private static UUID serviceIdOf(ServiceEvent event) {
        if (event.service() == null || event.service().id() == null) {
            log.warn("Ignoring a catalog event without a service id");
            return null;
        }
        return event.service().id();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ServiceEvent(Service service) {

        @JsonIgnoreProperties(ignoreUnknown = true)
        record Service(UUID id) {
        }
    }
}
