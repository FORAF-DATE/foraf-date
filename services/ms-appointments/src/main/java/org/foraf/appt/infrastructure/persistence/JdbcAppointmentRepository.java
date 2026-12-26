package org.foraf.appt.infrastructure.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.foraf.appt.application.port.AppointmentRepository;
import org.foraf.appt.application.port.SlotUnavailableException;
import org.foraf.appt.domain.Appointment;
import org.foraf.appt.domain.AppointmentRules;
import org.foraf.appt.domain.AppointmentStatus;
import org.foraf.appt.domain.TimeSlot;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JdbcAppointmentRepository implements AppointmentRepository {

    private static final String COLUMNS = """
            id, patient_id, specialist_id, service_id, start_at, end_at, status, hold_expires_at, check_in_token,
            checked_in_at, needs_reschedule, reschedule_count""";

    /** What the database constraints mean for whoever wanted the slot. */
    private static final Map<String, String> CONFLICTS = Map.of(
            "ex_appointments_specialist_overlap", "The slot has just been taken",
            "ex_appointments_patient_overlap", "The patient already has an appointment at that time",
            "uq_appointments_patient_hold", "The patient already has a slot on hold",
            "uq_appointments_idempotency", "The same request is already being processed");

    private final JdbcClient jdbc;

    public JdbcAppointmentRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public AppointmentRules rules() {
        return jdbc.sql("SELECT * FROM appointment_settings WHERE id = 1")
                .query((row, index) -> new AppointmentRules(
                        Duration.ofMinutes(row.getInt("hold_minutes")),
                        Duration.ofMinutes(row.getInt("min_notice_minutes")),
                        Duration.ofDays(row.getInt("booking_horizon_days")),
                        Duration.ofHours(row.getInt("change_deadline_hours")),
                        row.getInt("max_reschedules"),
                        Duration.ofMinutes(row.getInt("check_in_opens_minutes")),
                        Duration.ofMinutes(row.getInt("check_in_closes_minutes"))))
                .single();
    }

    @Override
    public Optional<Appointment> findById(UUID id) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM appointments WHERE id = :id")
                .param("id", id)
                .query(JdbcAppointmentRepository::map)
                .optional();
    }

    @Override
    public Optional<Appointment> findByIdempotencyKey(UUID createdBy, String key) {
        return jdbc.sql("SELECT " + COLUMNS
                        + " FROM appointments WHERE created_by = :createdBy AND idempotency_key = :key")
                .param("createdBy", createdBy)
                .param("key", key)
                .query(JdbcAppointmentRepository::map)
                .optional();
    }

    @Override
    public List<TimeSlot> takenSlots(UUID specialistId, Instant from, Instant to, Instant now) {
        return jdbc.sql("""
                SELECT start_at, end_at FROM appointments
                WHERE specialist_id = :specialistId AND start_at < :to AND end_at > :from
                  AND status IN ('HELD', 'CONFIRMED', 'CHECKED_IN', 'IN_CONSULTATION')
                  AND (status <> 'HELD' OR hold_expires_at > :now)
                """)
                .param("specialistId", specialistId)
                .param("from", Timestamp.from(from))
                .param("to", Timestamp.from(to))
                .param("now", Timestamp.from(now))
                .query((row, index) -> new TimeSlot(instant(row, "start_at"), instant(row, "end_at")))
                .list();
    }

    @Override
    @Transactional
    public void insertHold(Appointment hold, UUID createdBy, String idempotencyKey, Instant now) {
        expireStaleHolds(now);
        try {
            jdbc.sql("""
                    INSERT INTO appointments (id, patient_id, specialist_id, service_id, start_at, end_at, status,
                                              hold_expires_at, idempotency_key, created_by)
                    VALUES (:id, :patientId, :specialistId, :serviceId, :startAt, :endAt, :status,
                            :holdExpiresAt, :key, :createdBy)
                    """)
                    .param("id", hold.id())
                    .param("patientId", hold.patientId())
                    .param("specialistId", hold.specialistId())
                    .param("serviceId", hold.serviceId())
                    .param("startAt", Timestamp.from(hold.slot().start()))
                    .param("endAt", Timestamp.from(hold.slot().end()))
                    .param("status", hold.status().name())
                    .param("holdExpiresAt", Timestamp.from(hold.holdExpiresAt()))
                    .param("key", idempotencyKey)
                    .param("createdBy", createdBy)
                    .update();
        } catch (DataIntegrityViolationException violation) {
            String cause = violation.getMostSpecificCause().getMessage();
            throw CONFLICTS.entrySet().stream()
                    .filter(conflict -> cause.contains(conflict.getKey()))
                    .findFirst()
                    .<RuntimeException>map(conflict -> new SlotUnavailableException(conflict.getValue()))
                    .orElse(violation);
        }
        record(hold.id(), null, hold.status(), createdBy);
    }

    @Override
    @Transactional
    public void updateStatus(Appointment changed, AppointmentStatus previous, UUID actorId) {
        int updated = jdbc.sql("""
                UPDATE appointments
                SET status = :status, hold_expires_at = :holdExpiresAt, updated_at = now(), version = version + 1
                WHERE id = :id AND status = :previous
                """)
                .param("id", changed.id())
                .param("status", changed.status().name())
                .param("holdExpiresAt", changed.holdExpiresAt() == null ? null
                        : Timestamp.from(changed.holdExpiresAt()))
                .param("previous", previous.name())
                .update();
        if (updated == 0) {
            throw new SlotUnavailableException("The appointment changed in the meantime");
        }
        record(changed.id(), previous, changed.status(), actorId);
    }

    @Override
    @Transactional
    public void expireStaleHolds(Instant now) {
        jdbc.sql("""
                WITH expired AS (
                    UPDATE appointments
                    SET status = 'EXPIRED', hold_expires_at = NULL, updated_at = now(), version = version + 1
                    WHERE status = 'HELD' AND hold_expires_at <= :now
                    RETURNING id
                )
                INSERT INTO appointment_history (id, appointment_id, from_status, to_status)
                SELECT gen_random_uuid(), id, 'HELD', 'EXPIRED' FROM expired
                """)
                .param("now", Timestamp.from(now))
                .update();
    }

    private void record(UUID appointmentId, AppointmentStatus from, AppointmentStatus to, UUID actorId) {
        jdbc.sql("""
                INSERT INTO appointment_history (id, appointment_id, from_status, to_status, actor_id)
                VALUES (:id, :appointmentId, :from, :to, :actorId)
                """)
                .param("id", UUID.randomUUID())
                .param("appointmentId", appointmentId)
                .param("from", from == null ? null : from.name())
                .param("to", to.name())
                .param("actorId", actorId)
                .update();
    }

    private static Appointment map(ResultSet row, int index) throws SQLException {
        return new Appointment(row.getObject("id", UUID.class), row.getObject("patient_id", UUID.class),
                row.getObject("specialist_id", UUID.class), row.getObject("service_id", UUID.class),
                new TimeSlot(instant(row, "start_at"), instant(row, "end_at")),
                AppointmentStatus.valueOf(row.getString("status")), instant(row, "hold_expires_at"),
                row.getObject("check_in_token", UUID.class), instant(row, "checked_in_at"),
                row.getBoolean("needs_reschedule"), row.getInt("reschedule_count"));
    }

    private static Instant instant(ResultSet row, String column) throws SQLException {
        Timestamp value = row.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
