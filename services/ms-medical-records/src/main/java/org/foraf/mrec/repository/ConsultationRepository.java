package org.foraf.mrec.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.foraf.mrec.model.Addendum;
import org.foraf.mrec.model.AppointmentSummary;
import org.foraf.mrec.model.ClinicalContent;
import org.foraf.mrec.model.ConflictException;
import org.foraf.mrec.model.Consultation;
import org.foraf.mrec.model.PrescriptionItem;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ConsultationRepository {

    private final JdbcClient jdbc;

    public ConsultationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Consultation> findById(UUID id) {
        return jdbc.sql("SELECT * FROM consultations WHERE id = :id").param("id", id).query(this::map).optional();
    }

    public Optional<Consultation> findByAppointment(UUID appointmentId) {
        return jdbc.sql("SELECT * FROM consultations WHERE appointment_id = :id").param("id", appointmentId)
                .query(this::map).optional();
    }

    public List<Consultation> findByPatient(UUID patientId) {
        return jdbc.sql("SELECT * FROM consultations WHERE patient_id = :id ORDER BY appointment_start DESC")
                .param("id", patientId).query(this::map).list();
    }

    public UUID insert(AppointmentSummary appointment, ClinicalContent content) {
        UUID id = UUID.randomUUID();
        int inserted = jdbc.sql("""
                INSERT INTO consultations (id, appointment_id, patient_id, specialist_id, appointment_start,
                    service_name, specialist_name, reason, diagnosis, instructions, private_observations)
                VALUES (:id, :appointment, :patient, :specialist, :start, :service, :specialistName, :reason,
                    :diagnosis, :instructions, :observations)
                ON CONFLICT (appointment_id) DO NOTHING
                """)
                .param("id", id)
                .param("appointment", appointment.appointmentId())
                .param("patient", appointment.patientId())
                .param("specialist", appointment.specialistId())
                .param("start", Timestamp.from(appointment.startAt()))
                .param("service", appointment.serviceName())
                .param("specialistName", appointment.specialistName())
                .param("reason", content.reason())
                .param("diagnosis", content.diagnosis())
                .param("instructions", content.instructions())
                .param("observations", content.privateObservations())
                .update();
        if (inserted == 0) {
            throw new ConflictException("The consultation changed since it was opened");
        }
        replacePrescription(id, content.prescription());
        return id;
    }

    public void updateDraft(UUID id, long readVersion, ClinicalContent content) {
        int updated = jdbc.sql("""
                UPDATE consultations SET reason = :reason, diagnosis = :diagnosis, instructions = :instructions,
                    private_observations = :observations, version = version + 1, updated_at = now()
                WHERE id = :id AND version = :version AND status = 'DRAFT'
                """)
                .param("reason", content.reason())
                .param("diagnosis", content.diagnosis())
                .param("instructions", content.instructions())
                .param("observations", content.privateObservations())
                .param("id", id)
                .param("version", readVersion)
                .update();
        requireApplied(updated);
        replacePrescription(id, content.prescription());
    }

    public void sign(UUID id, long readVersion) {
        requireApplied(jdbc.sql("""
                UPDATE consultations SET status = 'SIGNED', signed_at = now(), version = version + 1, updated_at = now()
                WHERE id = :id AND version = :version AND status = 'DRAFT'
                """)
                .param("id", id)
                .param("version", readVersion)
                .update());
    }

    public void addAddendum(UUID consultationId, UUID specialistId, String note, boolean visibleToPatient) {
        jdbc.sql("""
                INSERT INTO addenda (id, consultation_id, specialist_id, note, visible_to_patient)
                VALUES (:id, :consultation, :specialist, :note, :visible)
                """)
                .param("id", UUID.randomUUID())
                .param("consultation", consultationId)
                .param("specialist", specialistId)
                .param("note", note)
                .param("visible", visibleToPatient)
                .update();
    }

    private static void requireApplied(int rows) {
        if (rows == 0) {
            throw new ConflictException("The consultation changed since it was opened");
        }
    }

    private void replacePrescription(UUID consultationId, List<PrescriptionItem> items) {
        jdbc.sql("DELETE FROM prescription_items WHERE consultation_id = :id").param("id", consultationId).update();
        for (int position = 0; position < items.size(); position++) {
            PrescriptionItem item = items.get(position);
            jdbc.sql("""
                    INSERT INTO prescription_items (id, consultation_id, medication, dose, frequency, duration, position)
                    VALUES (:id, :consultation, :medication, :dose, :frequency, :duration, :position)
                    """)
                    .param("id", UUID.randomUUID())
                    .param("consultation", consultationId)
                    .param("medication", item.medication())
                    .param("dose", item.dose())
                    .param("frequency", item.frequency())
                    .param("duration", item.duration())
                    .param("position", position)
                    .update();
        }
    }

    private Consultation map(ResultSet row, int number) throws SQLException {
        UUID id = row.getObject("id", UUID.class);
        List<PrescriptionItem> items = jdbc.sql("""
                SELECT medication, dose, frequency, duration FROM prescription_items
                WHERE consultation_id = :id ORDER BY position
                """).param("id", id).query(PrescriptionItem.class).list();
        List<Addendum> addenda = jdbc.sql("""
                SELECT id, note, visible_to_patient, created_at FROM addenda
                WHERE consultation_id = :id ORDER BY created_at
                """).param("id", id)
                .query((added, index) -> new Addendum(added.getObject("id", UUID.class), added.getString("note"),
                        added.getBoolean("visible_to_patient"), added.getTimestamp("created_at").toInstant()))
                .list();
        Timestamp signedAt = row.getTimestamp("signed_at");
        Instant signed = signedAt == null ? null : signedAt.toInstant();
        return new Consultation(id, row.getObject("appointment_id", UUID.class),
                row.getObject("patient_id", UUID.class), row.getObject("specialist_id", UUID.class),
                row.getTimestamp("appointment_start").toInstant(), row.getString("service_name"),
                row.getString("specialist_name"), "SIGNED".equals(row.getString("status")), signed,
                row.getLong("version"),
                new ClinicalContent(row.getString("reason"), row.getString("diagnosis"), row.getString("instructions"),
                        row.getString("private_observations"), items),
                addenda);
    }
}
