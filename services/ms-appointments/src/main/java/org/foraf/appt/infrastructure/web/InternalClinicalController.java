package org.foraf.appt.infrastructure.web;

import java.util.List;
import java.util.UUID;
import org.foraf.appt.application.query.AppointmentQueryHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** For MS-Medical-Records, which proves itself with the shared secret instead of a user token. */
@RestController
@RequestMapping("/internal/v1/appointments")
public class InternalClinicalController {

    private final AppointmentQueryHandler appointments;
    private final InternalSecret secret;

    public InternalClinicalController(AppointmentQueryHandler appointments, InternalSecret secret) {
        this.appointments = appointments;
        this.secret = secret;
    }

    @GetMapping("/{id}/clinical-context")
    public AppointmentQueryHandler.ClinicalContext context(
            @RequestHeader(name = "X-Internal-Secret", required = false) String presented, @PathVariable UUID id) {
        secret.require(presented);
        return appointments.clinicalContext(id);
    }

    @GetMapping("/clinical-history")
    public List<AppointmentQueryHandler.ClinicalContext> history(
            @RequestHeader(name = "X-Internal-Secret", required = false) String presented,
            @RequestParam UUID patientId) {
        secret.require(presented);
        return appointments.clinicalHistory(patientId);
    }
}
