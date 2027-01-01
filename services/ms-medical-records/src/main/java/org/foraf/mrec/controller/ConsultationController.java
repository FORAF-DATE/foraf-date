package org.foraf.mrec.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.foraf.mrec.model.ClinicalContent;
import org.foraf.mrec.model.Consultation;
import org.foraf.mrec.model.PrescriptionItem;
import org.foraf.mrec.service.ConsultationService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/records")
@PreAuthorize("hasRole('OPHTHALMOLOGIST')")
public class ConsultationController {

    private static final int TEXT = 4000;

    private final ConsultationService service;

    public ConsultationController(ConsultationService service) {
        this.service = service;
    }

    /** {@code version} is the one read with the draft, and null while there is no record yet. */
    public record DraftRequest(Long version,
                               @NotNull @Size(max = TEXT) String reason,
                               @NotNull @Size(max = TEXT) String diagnosis,
                               @NotNull @Size(max = TEXT) String instructions,
                               @NotNull @Size(max = TEXT) String privateObservations,
                               @NotNull @Size(max = 30) List<@Valid @NotNull PrescriptionItem> prescription) {
    }

    public record SignRequest(@NotNull Long version) {
    }

    public record AddendumRequest(@NotBlank @Size(max = TEXT) String note, boolean visibleToPatient) {
    }

    @GetMapping("/patients/{patientId}/history")
    public List<ConsultationService.HistoryEntry> history(@PathVariable UUID patientId,
                                                          @AuthenticationPrincipal Jwt jwt) {
        return service.history(patientId, jwt.getTokenValue());
    }

    @GetMapping("/consultations/by-appointment/{appointmentId}")
    public ConsultationService.HistoryEntry byAppointment(@PathVariable UUID appointmentId,
                                                          @AuthenticationPrincipal Jwt jwt) {
        return service.byAppointment(appointmentId, jwt.getTokenValue());
    }

    @PutMapping("/consultations/by-appointment/{appointmentId}")
    public Consultation saveDraft(@PathVariable UUID appointmentId, @Valid @RequestBody DraftRequest request,
                                  @AuthenticationPrincipal Jwt jwt) {
        ClinicalContent content = new ClinicalContent(request.reason().trim(), request.diagnosis().trim(),
                request.instructions().trim(), request.privateObservations().trim(), request.prescription());
        return service.saveDraft(appointmentId, request.version(), content, jwt.getTokenValue());
    }

    @PostMapping("/consultations/{id}/sign")
    public Consultation sign(@PathVariable UUID id, @Valid @RequestBody SignRequest request,
                             @AuthenticationPrincipal Jwt jwt) {
        return service.sign(id, request.version(), jwt.getTokenValue());
    }

    @PostMapping("/consultations/{id}/addenda")
    public Consultation addAddendum(@PathVariable UUID id, @Valid @RequestBody AddendumRequest request,
                                    @AuthenticationPrincipal Jwt jwt) {
        return service.addAddendum(id, request.note().trim(), request.visibleToPatient(), jwt.getTokenValue());
    }
}
