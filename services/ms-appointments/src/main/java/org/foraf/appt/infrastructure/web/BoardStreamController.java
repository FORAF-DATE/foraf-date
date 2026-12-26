package org.foraf.appt.infrastructure.web;

import java.io.IOException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.foraf.appt.application.port.AppointmentChanged;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Tells open screens that the board or the queue changed, so they read it again. The notice carries no data. It
 * reaches the screens connected to this instance.
 */
@RestController
@RequestMapping("/api/v1/appointments")
public class BoardStreamController {

    /** A screen reconnects after this long, so its session is checked again. */
    private static final long CONNECTION_MILLIS = 5 * 60 * 1000L;

    private final Set<SseEmitter> screens = ConcurrentHashMap.newKeySet();

    @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @PreAuthorize("hasAnyRole('RECEPTIONIST', 'ADMIN', 'OPHTHALMOLOGIST')")
    public SseEmitter stream() {
        SseEmitter screen = new SseEmitter(CONNECTION_MILLIS);
        screen.onCompletion(() -> screens.remove(screen));
        screen.onTimeout(screen::complete);
        screen.onError(failure -> screens.remove(screen));
        screens.add(screen);
        send(screen, SseEmitter.event().comment("connected"));
        return screen;
    }

    @TransactionalEventListener
    public void changed(AppointmentChanged change) {
        screens.forEach(screen -> send(screen, SseEmitter.event().name("board-changed").data("{}")));
    }

    /** Keeps idle connections open and drops the closed ones. */
    @Scheduled(fixedDelayString = "PT20S")
    public void heartbeat() {
        screens.forEach(screen -> send(screen, SseEmitter.event().comment("alive")));
    }

    private void send(SseEmitter screen, SseEmitter.SseEventBuilder event) {
        try {
            screen.send(event);
        } catch (IOException | IllegalStateException closed) {
            screens.remove(screen);
        }
    }
}
