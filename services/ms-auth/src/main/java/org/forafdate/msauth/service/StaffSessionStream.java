package org.forafdate.msauth.service;

import java.io.IOException;
import java.util.concurrent.ConcurrentHashMap;
import org.forafdate.msauth.error.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Tells a signed-in staff member when their session stops being valid (closed by an administrator, expired or its
 * account disabled), so the desktop can sign them out at once. Every connection re-reads its session from the
 * database, so it works with several tasks and keeps nothing in shared memory. It carries no credentials: the only
 * event is {@value #EVENT_NAME}, after which the connection ends.
 */
@Component
public class StaffSessionStream {

    static final String EVENT_NAME = "session-ended";

    private static final Logger log = LoggerFactory.getLogger(StaffSessionStream.class);

    private final ConcurrentHashMap<SseEmitter, String> subscribers = new ConcurrentHashMap<>();
    private final SessionService sessionService;
    private final long timeoutMillis;

    public StaffSessionStream(SessionService sessionService,
                              @Value("${auth.session.stream.timeout-seconds}") long timeoutSeconds) {
        this.sessionService = sessionService;
        this.timeoutMillis = timeoutSeconds * 1000;
    }

    /** Opens the stream of a valid staff session; any other credential is refused as the session endpoints do. */
    public SseEmitter subscribe(String credential) {
        sessionService.requireActiveStaff(credential);
        SseEmitter emitter = new SseEmitter(timeoutMillis);
        emitter.onCompletion(() -> subscribers.remove(emitter));
        emitter.onTimeout(emitter::complete);
        emitter.onError(error -> subscribers.remove(emitter));
        subscribers.put(emitter, credential);
        // Sending right away commits the response headers, so the client knows the stream is open.
        send(emitter, SseEmitter.event().comment("connected"));
        return emitter;
    }

    @Scheduled(fixedDelayString = "${auth.session.stream.check-interval}")
    void checkSessions() {
        subscribers.forEach((emitter, credential) -> {
            try {
                sessionService.requireActiveStaff(credential);
            } catch (ApiException ended) {
                end(emitter);
            } catch (RuntimeException unavailable) {
                // The database could not be read: keep the connection and look again next time.
                log.debug("Could not check a staff session: {}", unavailable.getMessage());
            }
        });
    }

    @Scheduled(fixedDelayString = "25s")
    void heartbeat() {
        subscribers.keySet().forEach(emitter -> send(emitter, SseEmitter.event().comment("heartbeat")));
    }

    private void end(SseEmitter emitter) {
        subscribers.remove(emitter);
        try {
            emitter.send(SseEmitter.event().name(EVENT_NAME).data("{}"));
            emitter.complete();
        } catch (IOException | IllegalStateException failure) {
            log.debug("Could not announce the end of a staff session: {}", failure.getMessage());
        }
    }

    private void send(SseEmitter emitter, SseEmitter.SseEventBuilder event) {
        try {
            emitter.send(event);
        } catch (IOException | IllegalStateException failure) {
            // The client went away or the connection already completed.
            subscribers.remove(emitter);
            log.debug("Dropping a staff session stream: {}", failure.getMessage());
        }
    }
}
