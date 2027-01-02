package org.foraf.appt.infrastructure.web;

import java.io.IOException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Tells open screens that what they show changed, so they read it again: staff about the board and the queue,
 * anyone booking about the free times. The notices carry no data; each instance tells the screens connected to it.
 */
@RestController
@RequestMapping("/api/v1/appointments")
public class BoardStreamController {

    /** A screen reconnects after this long, so its session is checked again. */
    private static final long CONNECTION_MILLIS = 5 * 60 * 1000L;

    private final Set<SseEmitter> boards = ConcurrentHashMap.newKeySet();
    private final Set<SseEmitter> bookings = ConcurrentHashMap.newKeySet();

    @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @PreAuthorize("hasAnyRole('RECEPTIONIST', 'ADMIN', 'OPHTHALMOLOGIST')")
    public SseEmitter board() {
        return open(boards);
    }

    @GetMapping(path = "/availability/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @PreAuthorize("hasAnyRole('PATIENT', 'RECEPTIONIST', 'ADMIN')")
    public SseEmitter availability() {
        return open(bookings);
    }

    public void changed() {
        boards.forEach(screen -> send(boards, screen, SseEmitter.event().name("board-changed").data("{}")));
        bookings.forEach(screen -> send(bookings, screen,
                SseEmitter.event().name("availability-changed").data("{}")));
    }

    /** Keeps idle connections open and drops the closed ones. */
    @Scheduled(fixedDelayString = "PT20S")
    public void heartbeat() {
        boards.forEach(screen -> send(boards, screen, SseEmitter.event().comment("alive")));
        bookings.forEach(screen -> send(bookings, screen, SseEmitter.event().comment("alive")));
    }

    private SseEmitter open(Set<SseEmitter> screens) {
        SseEmitter screen = new SseEmitter(CONNECTION_MILLIS);
        screen.onCompletion(() -> screens.remove(screen));
        screen.onTimeout(screen::complete);
        screen.onError(failure -> screens.remove(screen));
        screens.add(screen);
        send(screens, screen, SseEmitter.event().comment("connected"));
        return screen;
    }

    private void send(Set<SseEmitter> screens, SseEmitter screen, SseEmitter.SseEventBuilder event) {
        try {
            screen.send(event);
        } catch (IOException | IllegalStateException closed) {
            screens.remove(screen);
        }
    }
}
