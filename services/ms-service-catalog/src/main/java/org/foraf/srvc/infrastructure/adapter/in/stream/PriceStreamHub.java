package org.foraf.srvc.infrastructure.adapter.in.stream;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArraySet;
import org.foraf.srvc.domain.model.PriceUpdate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Keeps the SSE connections of this instance and pushes price and service updates to them. Connections that complete, time out,
 * fail, or cannot be written to are dropped.
 */
@Component
public class PriceStreamHub {

    static final String EVENT_NAME = "price-update";
    static final String SERVICES_EVENT_NAME = "service-update";

    private static final Logger log = LoggerFactory.getLogger(PriceStreamHub.class);

    private final CopyOnWriteArraySet<SseEmitter> subscribers = new CopyOnWriteArraySet<>();
    /** Screens that only follow the service list, such as a patient's: they never receive the price. */
    private final CopyOnWriteArraySet<SseEmitter> serviceSubscribers = new CopyOnWriteArraySet<>();
    private final PriceStreamProperties properties;

    public PriceStreamHub(PriceStreamProperties properties) {
        this.properties = properties;
    }

    public SseEmitter subscribe() {
        return register(subscribers);
    }

    public SseEmitter subscribeToServices() {
        return register(serviceSubscribers);
    }

    private SseEmitter register(CopyOnWriteArraySet<SseEmitter> audience) {
        SseEmitter emitter = new SseEmitter(properties.timeout().toMillis());
        emitter.onCompletion(() -> drop(emitter));
        emitter.onTimeout(emitter::complete);
        emitter.onError(error -> drop(emitter));
        audience.add(emitter);
        // Sending right away commits the response headers, so the client knows the stream is open.
        send(emitter, SseEmitter.event().comment("connected"));
        return emitter;
    }

    public void broadcast(PriceUpdate update) {
        for (SseEmitter subscriber : subscribers) {
            send(subscriber, SseEmitter.event().name(EVENT_NAME).data(update));
        }
    }

    /** The event carries no data: each screen reads again what it is allowed to see. */
    public void broadcastServicesChanged() {
        for (CopyOnWriteArraySet<SseEmitter> audience : List.of(subscribers, serviceSubscribers)) {
            for (SseEmitter subscriber : audience) {
                send(subscriber, SseEmitter.event().name(SERVICES_EVENT_NAME).data("{}"));
            }
        }
    }

    @Scheduled(fixedDelayString = "${srvc.stream.heartbeat-interval:25s}")
    void heartbeat() {
        for (CopyOnWriteArraySet<SseEmitter> audience : List.of(subscribers, serviceSubscribers)) {
            for (SseEmitter subscriber : audience) {
                send(subscriber, SseEmitter.event().comment("heartbeat"));
            }
        }
    }

    private void drop(SseEmitter subscriber) {
        subscribers.remove(subscriber);
        serviceSubscribers.remove(subscriber);
    }

    private void send(SseEmitter subscriber, SseEmitter.SseEventBuilder event) {
        try {
            subscriber.send(event);
        } catch (IOException | IllegalStateException failure) {
            // The client went away or the connection already completed.
            drop(subscriber);
            log.debug("Dropping a price stream connection: {}", failure.getMessage());
        }
    }
}
