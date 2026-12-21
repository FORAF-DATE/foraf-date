package org.foraf.srvc.domain.model;

/** The catalog events published when a service changes; the event name is also the RabbitMQ routing key. */
public enum ServiceChangeType {
    STATUS_CHANGED("catalog.service.status-changed");

    private final String eventName;

    ServiceChangeType(String eventName) {
        this.eventName = eventName;
    }

    public String eventName() {
        return eventName;
    }
}
