package org.foraf.appt.infrastructure.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.foraf.appt.application.command.ClinicCommandHandler;
import org.foraf.appt.application.query.AppointmentQueryHandler;
import org.foraf.appt.domain.Appointment;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Reception registers arrivals and corrections; the ophthalmologist runs their own consultations. */
@RestController
@RequestMapping("/api/v1/appointments")
public class ClinicController {

    private static final String RECEPTION = "hasRole('RECEPTIONIST')";
    private static final String SPECIALIST = "hasRole('OPHTHALMOLOGIST')";

    private final ClinicCommandHandler commands;
    private final AppointmentQueryHandler queries;

    public ClinicController(ClinicCommandHandler commands, AppointmentQueryHandler queries) {
        this.commands = commands;
        this.queries = queries;
    }

    @PostMapping("/{id}/check-in")
    @PreAuthorize(RECEPTION)
    public AppointmentController.AppointmentView checkIn(@PathVariable UUID id, JwtAuthenticationToken caller) {
        return view(commands.checkIn(id, callerId(caller)));
    }

    @PostMapping("/check-in")
    @PreAuthorize(RECEPTION)
    public AppointmentController.AppointmentView checkInByCode(@Valid @RequestBody CheckInRequest request,
                                                               JwtAuthenticationToken caller) {
        return view(commands.checkInByToken(request.token(), callerId(caller)));
    }

    @PostMapping("/{id}/no-show-correction")
    @PreAuthorize(RECEPTION)
    public AppointmentController.AppointmentView correctNoShow(@PathVariable UUID id,
                                                               @Valid @RequestBody ReasonRequest request,
                                                               JwtAuthenticationToken caller) {
        return view(commands.correctNoShow(id, request.reason(), callerId(caller)));
    }

    @PostMapping("/{id}/not-attended")
    @PreAuthorize(RECEPTION)
    public AppointmentController.AppointmentView notAttended(@PathVariable UUID id,
                                                             @Valid @RequestBody ReasonRequest request,
                                                             JwtAuthenticationToken caller) {
        return view(commands.markNotAttended(id, request.reason(), callerId(caller)));
    }

    @PostMapping("/{id}/start")
    @PreAuthorize(SPECIALIST)
    public AppointmentController.AppointmentView start(@PathVariable UUID id, JwtAuthenticationToken caller) {
        return view(commands.startConsultation(id, callerId(caller), caller.getToken().getTokenValue()));
    }

    @PostMapping("/{id}/complete")
    @PreAuthorize(SPECIALIST)
    public AppointmentController.AppointmentView complete(@PathVariable UUID id, JwtAuthenticationToken caller) {
        return view(commands.completeConsultation(id, callerId(caller), caller.getToken().getTokenValue()));
    }

    private AppointmentController.AppointmentView view(Appointment appointment) {
        return AppointmentController.AppointmentView.from(queries.view(appointment), false);
    }

    private static UUID callerId(JwtAuthenticationToken caller) {
        return UUID.fromString(caller.getToken().getSubject());
    }

    public record CheckInRequest(@NotNull UUID token) {
    }

    public record ReasonRequest(@NotBlank @Size(max = 500) String reason) {
    }
}
