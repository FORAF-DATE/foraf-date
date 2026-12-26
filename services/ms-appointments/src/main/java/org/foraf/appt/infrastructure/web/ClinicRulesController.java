package org.foraf.appt.infrastructure.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.foraf.appt.application.port.AppointmentRepository;
import org.foraf.appt.application.query.DayBoardQueryHandler;
import org.foraf.appt.domain.Appointment;
import org.foraf.appt.domain.AppointmentRules;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The clinic's appointment rules, and the appointments a schedule change left to be moved. */
@RestController
@RequestMapping("/api/v1/appointments")
public class ClinicRulesController {

    private final AppointmentRepository appointments;
    private final DayBoardQueryHandler board;

    public ClinicRulesController(AppointmentRepository appointments, DayBoardQueryHandler board) {
        this.appointments = appointments;
        this.board = board;
    }

    @GetMapping("/settings")
    @PreAuthorize("hasRole('ADMIN')")
    public Settings settings() {
        return Settings.from(appointments.rules());
    }

    /** The new values apply to whatever happens from now on. */
    @PutMapping("/settings")
    @PreAuthorize("hasRole('ADMIN')")
    public Settings change(@Valid @RequestBody Settings settings, JwtAuthenticationToken caller) {
        appointments.saveRules(settings.toRules(), UUID.fromString(caller.getToken().getSubject()));
        return settings();
    }

    @GetMapping("/flagged")
    @PreAuthorize("hasAnyRole('RECEPTIONIST', 'ADMIN')")
    public List<Flagged> flagged() {
        return board.flagged().stream().map(Flagged::from).toList();
    }

    public record Settings(@NotNull @Min(1) @Max(60) Integer holdMinutes,
                           @NotNull @Min(0) @Max(10080) Integer minimumNoticeMinutes,
                           @NotNull @Min(1) @Max(365) Integer bookingHorizonDays,
                           @NotNull @Min(0) @Max(720) Integer changeDeadlineHours,
                           @NotNull @Min(0) @Max(10) Integer maximumReschedules,
                           @NotNull @Min(0) @Max(240) Integer checkInOpensMinutes,
                           @NotNull @Min(0) @Max(240) Integer checkInClosesMinutes) {

        static Settings from(AppointmentRules rules) {
            return new Settings((int) rules.hold().toMinutes(), (int) rules.minimumNotice().toMinutes(),
                    (int) rules.bookingHorizon().toDays(), (int) rules.changeDeadline().toHours(),
                    rules.maximumReschedules(), (int) rules.checkInOpens().toMinutes(),
                    (int) rules.checkInCloses().toMinutes());
        }

        AppointmentRules toRules() {
            return new AppointmentRules(Duration.ofMinutes(holdMinutes), Duration.ofMinutes(minimumNoticeMinutes),
                    Duration.ofDays(bookingHorizonDays), Duration.ofHours(changeDeadlineHours), maximumReschedules,
                    Duration.ofMinutes(checkInOpensMinutes), Duration.ofMinutes(checkInClosesMinutes));
        }
    }

    public record Flagged(UUID id, UUID patientId, String patientName, UUID specialistId, String specialistName,
                          UUID serviceId, String serviceName, Instant startAt) {

        static Flagged from(DayBoardQueryHandler.Entry entry) {
            Appointment appointment = entry.named().appointment();
            return new Flagged(appointment.id(), appointment.patientId(), entry.patientName(),
                    appointment.specialistId(), entry.named().specialistName(), appointment.serviceId(),
                    entry.named().serviceName(),
                    appointment.slot().start());
        }
    }
}
