package org.foraf.medp.infrastructure.web;

import java.util.UUID;
import org.foraf.medp.infrastructure.stream.AgendaStreamHub;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Server-Sent Events stream that tells clients when the schedule or the blocks of a specialist changed, so they can
 * refresh what they show. Events are not replayed: after (re)connecting, clients read the current state over REST.
 */
@RestController
@RequestMapping("/api/v1/medical-professionals/specialists")
class AgendaStreamController {

    private final AgendaStreamHub hub;

    AgendaStreamController(AgendaStreamHub hub) {
        this.hub = hub;
    }

    @GetMapping(path = "/availability-stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter stream(@RequestParam(required = false) UUID specialistId) {
        return hub.subscribe(specialistId);
    }
}
