package org.foraf.medp.infrastructure.stream;

import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArraySet;
import org.foraf.medp.domain.AgendaUpdate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Keeps the SSE connections of this instance and pushes agenda updates to them. A connection may follow a single
 * specialist or all of them. Connections that complete, time out, fail, or cannot be written to are dropped.
 */
@Component
public class AgendaStreamHub {

    static final String EVENT_NAME = "agenda-update";

    private static final Logger log = LoggerFactory.getLogger(AgendaStreamHub.class);

    private record Subscriber(SseEmitter emitter, UUID specialistId) {
    }

    private final CopyOnWriteArraySet<Subscriber> subscribers = new CopyOnWriteArraySet<>();
    private final AgendaStreamProperties properties;

    public AgendaStreamHub(AgendaStreamProperties properties) {
        this.properties = properties;
    }

    /** Opens a connection for the updates of one specialist, or of every specialist when the id is {@code null}. */
    public SseEmitter subscribe(UUID specialistId) {
        SseEmitter emitter = new SseEmitter(properties.timeout().toMillis());
        Subscriber subscriber = new Subscriber(emitter, specialistId);
        emitter.onCompletion(() -> subscribers.remove(subscriber));
        emitter.onTimeout(emitter::complete);
        emitter.onError(error -> subscribers.remove(subscriber));
        subscribers.add(subscriber);
        // Sending right away commits the response headers, so the client knows the stream is open.
        send(subscriber, SseEmitter.event().comment("connected"));
        return emitter;
    }

    /** Pushes an update to every connection that follows the specialist of the update. */
    public void broadcast(AgendaUpdate update) {
        for (Subscriber subscriber : subscribers) {
            if (subscriber.specialistId() == null || subscriber.specialistId().equals(update.specialistId())) {
                send(subscriber, SseEmitter.event().name(EVENT_NAME).data(update));
            }
        }
    }

    @Scheduled(fixedDelayString = "${medp.stream.heartbeat-interval:25s}")
    void heartbeat() {
        for (Subscriber subscriber : subscribers) {
            send(subscriber, SseEmitter.event().comment("heartbeat"));
        }
    }

    int connections() {
        return subscribers.size();
    }

    private void send(Subscriber subscriber, SseEmitter.SseEventBuilder event) {
        try {
            subscriber.emitter().send(event);
        } catch (IOException | IllegalStateException failure) {
            // The client went away or the connection already completed.
            subscribers.remove(subscriber);
            log.debug("Dropping an agenda stream connection: {}", failure.getMessage());
        }
    }
}
