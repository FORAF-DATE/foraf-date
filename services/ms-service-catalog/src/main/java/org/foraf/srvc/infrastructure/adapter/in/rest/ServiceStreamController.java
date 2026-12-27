package org.foraf.srvc.infrastructure.adapter.in.rest;

import org.foraf.srvc.infrastructure.adapter.in.stream.PriceStreamHub;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** Server-Sent Events stream that tells any signed-in screen when the service list changed. */
@RestController
@RequestMapping("/api/v1/services")
class ServiceStreamController {

    private final PriceStreamHub hub;

    ServiceStreamController(PriceStreamHub hub) {
        this.hub = hub;
    }

    @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter stream() {
        return hub.subscribeToServices();
    }
}
