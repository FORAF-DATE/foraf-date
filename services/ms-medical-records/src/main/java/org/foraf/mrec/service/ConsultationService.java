package org.foraf.mrec.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.foraf.mrec.client.Appointments;
import org.foraf.mrec.client.Specialists;
import org.foraf.mrec.model.AppointmentSummary;
import org.foraf.mrec.model.ClinicalContent;
import org.foraf.mrec.model.ConflictException;
import org.foraf.mrec.model.Consultation;
import org.foraf.mrec.model.ForbiddenException;
import org.foraf.mrec.model.NotFoundException;
import org.foraf.mrec.repository.ConsultationRepository;
import org.foraf.mrec.repository.Outbox;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * What an ophthalmologist does with records. The other services are asked before a transaction opens, so a slow one
 * never holds a database connection.
 */
@Service
public class ConsultationService {

    private final ConsultationRepository consultations;
    private final Outbox outbox;
    private final Appointments appointments;
    private final Specialists specialists;
    private final TransactionTemplate transaction;

    public ConsultationService(ConsultationRepository consultations, Outbox outbox, Appointments appointments,
                               Specialists specialists, TransactionTemplate transaction) {
        this.consultations = consultations;
        this.outbox = outbox;
        this.appointments = appointments;
        this.specialists = specialists;
        this.transaction = transaction;
    }

    /** An appointment of the history and its record; {@code record} is null when there is none the caller may read. */
    public record HistoryEntry(AppointmentSummary appointment, boolean editable, Consultation record) {
    }

    public List<HistoryEntry> history(UUID patientId, String token) {
        UUID specialist = specialists.own(token);
        List<AppointmentSummary> found = appointments.ofPatient(patientId);
        requireTreats(specialist, found);
        Map<UUID, Consultation> records = consultations.findByPatient(patientId).stream()
                .collect(Collectors.toMap(Consultation::appointmentId, Function.identity()));
        return found.stream().map(appointment -> entry(appointment, records.get(appointment.appointmentId()),
                specialist)).toList();
    }

    public HistoryEntry byAppointment(UUID appointmentId, String token) {
        UUID specialist = specialists.own(token);
        AppointmentSummary appointment = appointments.find(appointmentId);
        if (!appointment.specialistId().equals(specialist)) {
            requireTreats(specialist, appointments.ofPatient(appointment.patientId()));
        }
        return entry(appointment, consultations.findByAppointment(appointmentId).orElse(null), specialist);
    }

    public Consultation saveDraft(UUID appointmentId, Long readVersion, ClinicalContent content, String token) {
        UUID specialist = specialists.own(token);
        AppointmentSummary appointment = appointments.find(appointmentId);
        if (!appointment.specialistId().equals(specialist)) {
            throw new ForbiddenException("Only the ophthalmologist of the appointment can change its record");
        }
        if (!appointment.acceptsRecord()) {
            throw new ConflictException("The record is written only while the consultation is in progress");
        }
        return transaction.execute(status -> {
            consultations.findByAppointment(appointmentId).ifPresentOrElse(existing -> {
                existing.requireAuthor(specialist);
                existing.requireEditable(readVersion);
                consultations.updateDraft(existing.id(), readVersion, content);
            }, () -> consultations.insert(appointment, content));
            return consultations.findByAppointment(appointmentId).orElseThrow();
        });
    }

    public Consultation sign(UUID consultationId, Long readVersion, String token) {
        UUID specialist = specialists.own(token);
        return transaction.execute(status -> {
            Consultation draft = require(consultationId);
            draft.requireAuthor(specialist);
            draft.requireSignable(readVersion);
            consultations.sign(consultationId, readVersion);
            outbox.add("consultation.signed", draft);
            return require(consultationId);
        });
    }

    public Consultation addAddendum(UUID consultationId, String note, boolean visibleToPatient, String token) {
        UUID specialist = specialists.own(token);
        return transaction.execute(status -> {
            Consultation signed = require(consultationId);
            signed.requireAuthor(specialist);
            signed.requireSigned();
            consultations.addAddendum(consultationId, specialist, note, visibleToPatient);
            outbox.add("consultation.amended", signed);
            return require(consultationId);
        });
    }

    private Consultation require(UUID id) {
        return consultations.findById(id)
                .orElseThrow(() -> new NotFoundException("The consultation does not exist"));
    }

    /** A history is open only to an ophthalmologist who has an appointment with that patient. */
    private static void requireTreats(UUID specialist, List<AppointmentSummary> patientAppointments) {
        if (patientAppointments.stream().noneMatch(appointment -> appointment.specialistId().equals(specialist))) {
            throw new ForbiddenException("You have no access to the history of this patient");
        }
    }

    private static HistoryEntry entry(AppointmentSummary appointment, Consultation record, UUID specialist) {
        boolean own = appointment.specialistId().equals(specialist);
        // A draft is only for its author.
        Consultation readable = record != null && (record.signed() || record.writtenBy(specialist)) ? record : null;
        boolean editable = own && appointment.acceptsRecord() && (record == null || !record.signed());
        return new HistoryEntry(appointment, editable, readable);
    }
}
