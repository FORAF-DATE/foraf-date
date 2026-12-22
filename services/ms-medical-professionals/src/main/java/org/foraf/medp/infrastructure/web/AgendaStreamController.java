package org.foraf.medp.infrastructure.web;

import java.util.UUID;
import org.foraf.medp.application.usecase.SpecialistQueryHandler;
import org.foraf.medp.domain.Caller;
import org.foraf.medp.domain.CallerRole;
import org.foraf.medp.domain.ProfileAccessDeniedException;
import org.foraf.medp.infrastructure.stream.AgendaStreamHub;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Server-Sent Events stream that tells clients when the schedule or the blocks of a specialist changed, so they can
 * refresh what they show. Events are not replayed: after (re)connecting, clients read the current state over REST.
 * An administrator may follow every specialist or one of them; an ophthalmologist only their own agenda.
 */
@RestController
@RequestMapping("/api/v1/medical-professionals/specialists")
class AgendaStreamController {

    private final AgendaStreamHub hub;
    private final SpecialistQueryHandler specialists;

    AgendaStreamController(AgendaStreamHub hub, SpecialistQueryHandler specialists) {
        this.hub = hub;
        this.specialists = specialists;
    }

    @GetMapping(path = "/availability-stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter stream(Authentication authentication, @RequestParam(required = false) UUID specialistId) {
        Caller caller = CallerResolver.from(authentication);
        if (caller.role() == CallerRole.OPHTHALMOLOGIST) {
            if (specialistId == null) {
                throw new ProfileAccessDeniedException("Only an administrator can follow every specialist");
            }
            if (!specialists.own(caller).id().equals(specialistId)) {
                throw new ProfileAccessDeniedException("An ophthalmologist can only follow their own agenda");
            }
        }
        return hub.subscribe(specialistId);
    }
}
