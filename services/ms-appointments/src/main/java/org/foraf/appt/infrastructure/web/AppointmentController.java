package org.foraf.appt.infrastructure.web;

import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.foraf.appt.application.command.HoldCommandHandler;
import org.foraf.appt.application.port.Specialist;
import org.foraf.appt.application.query.AvailabilityQueryHandler;
import org.foraf.appt.domain.ActorType;
import org.foraf.appt.domain.Appointment;
import org.foraf.appt.domain.TimeSlot;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/appointments")
@PreAuthorize("hasAnyRole('PATIENT', 'RECEPTIONIST', 'ADMIN')")
public class AppointmentController {

    private static final int MAX_RANGE_DAYS = 31;
    private static final int MAX_KEY_LENGTH = 80;

    private final AvailabilityQueryHandler availability;
    private final HoldCommandHandler holds;

    public AppointmentController(AvailabilityQueryHandler availability, HoldCommandHandler holds) {
        this.availability = availability;
        this.holds = holds;
    }

    @GetMapping("/specialists")
    public List<Specialist> specialists(@RequestParam UUID serviceId) {
        return availability.specialists(serviceId);
    }

    @GetMapping("/availability")
    public List<TimeSlot> availability(@RequestParam UUID specialistId, @RequestParam UUID serviceId,
                                       @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                       @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                       JwtAuthenticationToken caller) {
        long days = ChronoUnit.DAYS.between(from, to) + 1;
        if (days < 1 || days > MAX_RANGE_DAYS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "The dates must cover from 1 to " + MAX_RANGE_DAYS + " days");
        }
        return availability.freeSlots(specialistId, serviceId, from, to, actor(caller));
    }

    /** A patient holds for themselves; staff say for which patient. */
    @PostMapping("/holds")
    public ResponseEntity<HoldView> hold(@RequestHeader("Idempotency-Key") String key,
                                         @jakarta.validation.Valid @RequestBody HoldRequest request,
                                         JwtAuthenticationToken caller) {
        if (key.isBlank() || key.length() > MAX_KEY_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The Idempotency-Key is not valid");
        }
        ActorType actor = actor(caller);
        UUID callerId = callerId(caller);
        UUID patientId = request.patientId();
        if (actor == ActorType.PATIENT) {
            if (patientId != null && !patientId.equals(callerId)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Patients book only for themselves");
            }
            patientId = callerId;
        } else if (patientId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "patientId is required");
        }
        HoldCommandHandler.Result result = holds.hold(new HoldCommandHandler.Request(patientId,
                request.specialistId(), request.serviceId(), request.startAt()), callerId, actor, key);
        HoldView view = HoldView.from(result.appointment());
        return result.created()
                ? ResponseEntity.created(URI.create("/api/v1/appointments/" + view.id())).body(view)
                : ResponseEntity.ok(view);
    }

    @DeleteMapping("/holds/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void release(@PathVariable UUID id, JwtAuthenticationToken caller) {
        holds.release(id, callerId(caller), actor(caller));
    }

    private static UUID callerId(JwtAuthenticationToken caller) {
        return UUID.fromString(caller.getToken().getSubject());
    }

    private static ActorType actor(JwtAuthenticationToken caller) {
        List<String> roles = caller.getAuthorities().stream().map(Object::toString).toList();
        if (roles.contains("ROLE_ADMIN")) {
            return ActorType.ADMINISTRATOR;
        }
        return roles.contains("ROLE_RECEPTIONIST") ? ActorType.RECEPTIONIST : ActorType.PATIENT;
    }

    public record HoldRequest(UUID patientId, @NotNull UUID specialistId, @NotNull UUID serviceId,
                              @NotNull Instant startAt) {
    }

    public record HoldView(UUID id, UUID patientId, UUID specialistId, UUID serviceId, Instant startAt, Instant endAt,
                           String status, Instant holdExpiresAt) {

        static HoldView from(Appointment appointment) {
            return new HoldView(appointment.id(), appointment.patientId(), appointment.specialistId(),
                    appointment.serviceId(), appointment.slot().start(), appointment.slot().end(),
                    appointment.status().name(), appointment.holdExpiresAt());
        }
    }
}
