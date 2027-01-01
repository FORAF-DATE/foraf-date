package org.foraf.mrec.service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.foraf.mrec.model.Addendum;
import org.foraf.mrec.model.Consultation;
import org.foraf.mrec.model.NotFoundException;
import org.foraf.mrec.model.PrescriptionItem;
import org.foraf.mrec.repository.ConsultationRepository;
import org.springframework.stereotype.Service;

/** What a patient reads of their own signed records: never drafts, private observations or hidden notes. */
@Service
public class PatientRecordService {

    private final ConsultationRepository consultations;

    public PatientRecordService(ConsultationRepository consultations) {
        this.consultations = consultations;
    }

    public record PatientRecord(UUID id, UUID appointmentId, Instant appointmentStart, String serviceName,
                                String specialistName, Instant signedAt, String reason, String diagnosis,
                                String instructions, List<PrescriptionItem> prescription, List<Addendum> addenda) {
    }

    public List<PatientRecord> mine(UUID patientId) {
        return consultations.findByPatient(patientId).stream().filter(Consultation::signed)
                .map(PatientRecordService::view).toList();
    }

    public PatientRecord mine(UUID patientId, UUID consultationId) {
        return consultations.findById(consultationId)
                .filter(found -> found.signed() && found.patientId().equals(patientId))
                .map(PatientRecordService::view)
                .orElseThrow(() -> new NotFoundException("The consultation does not exist"));
    }

    private static PatientRecord view(Consultation record) {
        return new PatientRecord(record.id(), record.appointmentId(), record.appointmentStart(), record.serviceName(),
                record.specialistName(), record.signedAt(), record.content().reason(), record.content().diagnosis(),
                record.content().instructions(), record.content().prescription(),
                record.addenda().stream().filter(Addendum::visibleToPatient).toList());
    }
}
