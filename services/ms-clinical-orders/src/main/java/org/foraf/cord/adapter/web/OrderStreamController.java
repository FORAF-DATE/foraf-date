package org.foraf.cord.adapter.web;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Tells open screens that orders changed, so they read them again: a patient about their own, ophthalmologists about
 * any. The notices carry no data.
 */
@RestController
@RequestMapping("/api/v1/orders")
public class OrderStreamController {

    /** A screen reconnects after this long, so its session is checked again. */
    private static final long CONNECTION_MILLIS = 5 * 60 * 1000L;

    /** Each screen with the patient it belongs to; staff screens have no patient. */
    private final Map<SseEmitter, String> screens = new ConcurrentHashMap<>();
    private static final String STAFF = "";

    @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @PreAuthorize("hasAnyRole('PATIENT', 'OPHTHALMOLOGIST')")
    public SseEmitter stream(Authentication account) {
        boolean patient = account.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_PATIENT".equals(authority.getAuthority()));
        SseEmitter screen = new SseEmitter(CONNECTION_MILLIS);
        screen.onCompletion(() -> screens.remove(screen));
        screen.onTimeout(screen::complete);
        screen.onError(failure -> screens.remove(screen));
        screens.put(screen, patient ? account.getName() : STAFF);
        send(screen, SseEmitter.event().comment("connected"));
        return screen;
    }

    public void ordersChanged(UUID patientId) {
        screens.forEach((screen, owner) -> {
            if (STAFF.equals(owner) || owner.equals(patientId.toString())) {
                send(screen, SseEmitter.event().name("orders-changed").data("{}"));
            }
        });
    }

    /** Keeps idle connections open and drops the closed ones. */
    @Scheduled(fixedDelayString = "PT20S")
    public void heartbeat() {
        screens.keySet().forEach(screen -> send(screen, SseEmitter.event().comment("alive")));
    }

    private void send(SseEmitter screen, SseEmitter.SseEventBuilder event) {
        try {
            screen.send(event);
        } catch (IOException | IllegalStateException closed) {
            screens.remove(screen);
        }
    }
}
