package org.foraf.appt.infrastructure.web;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.foraf.appt.application.command.AppointmentCommandHandler;
import org.foraf.appt.application.command.HoldCommandHandler;
import org.foraf.appt.application.command.PaymentHoldHandler;
import org.foraf.appt.application.port.PatientMatch;
import org.foraf.appt.application.port.Specialist;
import org.foraf.appt.application.query.AppointmentQueryHandler;
import org.foraf.appt.application.query.AvailabilityQueryHandler;
import org.foraf.appt.domain.ActorType;
import org.foraf.appt.domain.ClinicCancellation;
import org.foraf.appt.domain.Appointment;
import org.foraf.appt.domain.TimeSlot;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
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
    private static final int MIN_SEARCH_LENGTH = 3;

    private final AvailabilityQueryHandler availability;
    private final HoldCommandHandler holds;

    private final AppointmentCommandHandler commands;
    private final AppointmentQueryHandler queries;
    private final Clock clock;
    private final PaymentHoldHandler payments;

    public AppointmentController(AvailabilityQueryHandler availability, HoldCommandHandler holds,
                                 AppointmentCommandHandler commands, AppointmentQueryHandler queries, Clock clock,
                                 PaymentHoldHandler payments) {
        this.payments = payments;
        this.availability = availability;
        this.holds = holds;
        this.commands = commands;
        this.queries = queries;
        this.clock = clock;
    }

    @GetMapping("/specialists")
    public List<Specialist> specialists(@RequestParam UUID serviceId) {
        return availability.specialists(serviceId);
    }

    @GetMapping("/availability")
    public List<TimeSlot> availability(@RequestParam UUID specialistId, @RequestParam UUID serviceId,
                                       @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                       @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                       @RequestParam(required = false) UUID patientId,
                                       @RequestParam(required = false) UUID appointmentId,
                                       JwtAuthenticationToken caller) {
        long days = ChronoUnit.DAYS.between(from, to) + 1;
        if (days < 1 || days > MAX_RANGE_DAYS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "The dates must cover from 1 to " + MAX_RANGE_DAYS + " days");
        }
        ActorType actor = actor(caller);
        // Times the patient already has are not offered: the caller's own, or those of whoever staff book for.
        UUID patient = appointmentId != null
                ? queries.require(appointmentId, callerId(caller), actor).patientId()
                : actor == ActorType.PATIENT ? callerId(caller) : patientId;
        return availability.freeSlots(specialistId, serviceId, from, to, actor, patient, appointmentId);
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
        HoldView view = view(result.appointment());
        return result.created()
                ? ResponseEntity.created(URI.create("/api/v1/appointments/" + view.id())).body(view)
                : ResponseEntity.ok(view);
    }

    @DeleteMapping("/holds/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void release(@PathVariable UUID id, JwtAuthenticationToken caller) {
        holds.release(id, callerId(caller), actor(caller));
    }

    /** The client could not pay because MS-Payments did not answer. */
    @PostMapping("/holds/{id}/payment-failure")
    public HoldView paymentFailure(@PathVariable UUID id, JwtAuthenticationToken caller) {
        return view(payments.paymentsUnreachable(id, callerId(caller), actor(caller)));
    }

    @PostMapping("/{id}/confirm")
    public AppointmentView confirm(@PathVariable UUID id, JwtAuthenticationToken caller) {
        commands.confirm(id, callerId(caller), actor(caller));
        return detail(id, caller);
    }

    @PostMapping("/{id}/cancel")
    public AppointmentView cancel(@PathVariable UUID id,
                                  @jakarta.validation.Valid @RequestBody(required = false) CancelRequest request,
                                  JwtAuthenticationToken caller) {
        commands.cancel(id, request == null ? null : request.reason(), callerId(caller), actor(caller));
        return detail(id, caller);
    }

    @PatchMapping("/{id}/schedule")
    public AppointmentView reschedule(@PathVariable UUID id,
                                      @jakarta.validation.Valid @RequestBody RescheduleRequest request,
                                      JwtAuthenticationToken caller) {
        commands.reschedule(id, request.specialistId(), request.startAt(), request.reason(), callerId(caller),
                actor(caller));
        return detail(id, caller);
    }

    /** The patient's appointments; the check-in token is only in the detail of each one. */
    @GetMapping("/me")
    @PreAuthorize("hasRole('PATIENT')")
    public List<AppointmentView> mine(JwtAuthenticationToken caller) {
        return queries.mine(callerId(caller)).stream().map(found -> AppointmentView.from(found, false)).toList();
    }

    @GetMapping("/{id}")
    public AppointmentView detail(@PathVariable UUID id, JwtAuthenticationToken caller) {
        return AppointmentView.from(queries.detail(id, callerId(caller), actor(caller)), true);
    }

    @GetMapping("/patients")
    @PreAuthorize("hasAnyRole('RECEPTIONIST', 'ADMIN')")
    public ResponseEntity<List<PatientMatch>> patients(@RequestParam String term) {
        String trimmed = term.strip();
        if (trimmed.length() < MIN_SEARCH_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Type at least " + MIN_SEARCH_LENGTH + " characters");
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(queries.searchPatients(trimmed));
    }

    private HoldView view(Appointment hold) {
        return HoldView.from(hold, clock.instant(), commands.paymentRequired(), queries.changeDeadline(hold));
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
                           String status, Instant holdExpiresAt, long secondsToConfirm, boolean paymentRequired,
                           int changeDeadlineHours, boolean deadlinePassed) {

        /** The seconds left do not depend on the clock of the device that counts them down. */
        static HoldView from(Appointment appointment, Instant now, boolean paymentRequired,
                             AppointmentQueryHandler.ChangeDeadline deadline) {
            return new HoldView(appointment.id(), appointment.patientId(), appointment.specialistId(),
                    appointment.serviceId(), appointment.slot().start(), appointment.slot().end(),
                    appointment.status().name(), appointment.holdExpiresAt(),
                    Math.max(0, Duration.between(now, appointment.holdExpiresAt()).toSeconds()), paymentRequired,
                    deadline.hours(), deadline.passed());
        }
    }

    public record CancelRequest(@Size(max = 500) String reason) {
    }

    public record RescheduleRequest(UUID specialistId, @NotNull Instant startAt, @Size(max = 500) String reason) {
    }

    public record AppointmentView(UUID id, UUID patientId, UUID specialistId, String specialistName, UUID serviceId,
                                  String serviceName, Instant startAt, Instant endAt, String status,
                                  String paymentStatus, boolean needsReschedule, int rescheduleCount,
                                  int changeDeadlineHours, boolean deadlinePassed,
                                  boolean reschedulesExhausted, UUID checkInToken, Long holdSecondsLeft,
                                  ClinicCancellation clinicCancellation) {

        static AppointmentView from(AppointmentQueryHandler.Named named, boolean withToken) {
            Appointment appointment = named.appointment();
            return new AppointmentView(appointment.id(), appointment.patientId(), appointment.specialistId(),
                    named.specialistName(), appointment.serviceId(), named.serviceName(), appointment.slot().start(),
                    appointment.slot().end(), appointment.status().name(), named.paymentStatus().name(),
                    appointment.needsReschedule(),
                    appointment.rescheduleCount(), named.changeDeadlineHours(), named.deadlinePassed(),
                    named.reschedulesExhausted(), withToken ? appointment.checkInToken() : null, named.holdSecondsLeft(),
                    named.clinicCancellation());
        }
    }
}
