package org.foraf.appt.infrastructure.persistence;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.stream.Collectors;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.foraf.appt.application.port.AppointmentChanged;
import org.foraf.appt.application.port.AppointmentEvent;
import org.foraf.appt.application.port.AppointmentRepository;
import org.foraf.appt.domain.PaymentStatus;
import org.foraf.appt.application.port.SlotHeld;
import org.foraf.appt.application.port.SlotUnavailableException;
import org.foraf.appt.application.port.SlotUnavailableException.Code;
import org.foraf.appt.domain.ClinicCancellation;
import org.foraf.appt.domain.Appointment;
import org.foraf.appt.domain.AppointmentRules;
import org.foraf.appt.domain.AppointmentStatus;
import org.foraf.appt.domain.TimeSlot;
import org.foraf.appt.infrastructure.config.MessagingConfig;
import org.springframework.context.ApplicationEventPublisher;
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
    private static final Map<String, SlotUnavailableException> CONFLICTS = Map.of(
            "ex_appointments_specialist_overlap",
            new SlotUnavailableException("The slot has just been taken"),
            "ex_appointments_patient_overlap",
            new SlotUnavailableException(Code.PATIENT_OVERLAP, "The patient already has an appointment at that time"),
            "uq_appointments_patient_hold",
            new SlotUnavailableException(Code.ALREADY_HOLDING, "The patient already has a slot on hold"),
            "uq_appointments_idempotency",
            new SlotUnavailableException(Code.DUPLICATE_REQUEST, "The same request is already being processed"));

    private final JdbcClient jdbc;

    private final ObjectMapper json;

    private final ApplicationEventPublisher changes;

    public JdbcAppointmentRepository(JdbcClient jdbc, ObjectMapper json, ApplicationEventPublisher changes) {
        this.jdbc = jdbc;
        this.json = json;
        this.changes = changes;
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
    public LocalTime closingTime() {
        return jdbc.sql("SELECT clinic_closes_at FROM appointment_settings WHERE id = 1")
                .query((row, index) -> row.getObject("clinic_closes_at", LocalTime.class))
                .single();
    }

    @Override
    public void saveClosingTime(LocalTime closes) {
        jdbc.sql("UPDATE appointment_settings SET clinic_closes_at = :closes WHERE id = 1")
                .param("closes", closes)
                .update();
    }

    @Override
    public void saveRules(AppointmentRules rules, UUID updatedBy) {
        jdbc.sql("""
                UPDATE appointment_settings
                SET hold_minutes = :hold, min_notice_minutes = :notice, booking_horizon_days = :horizon,
                    change_deadline_hours = :deadline, max_reschedules = :reschedules,
                    check_in_opens_minutes = :opens, check_in_closes_minutes = :closes,
                    updated_by = :updatedBy, updated_at = now()
                WHERE id = 1
                """)
                .param("hold", rules.hold().toMinutes())
                .param("notice", rules.minimumNotice().toMinutes())
                .param("horizon", rules.bookingHorizon().toDays())
                .param("deadline", rules.changeDeadline().toHours())
                .param("reschedules", rules.maximumReschedules())
                .param("opens", rules.checkInOpens().toMinutes())
                .param("closes", rules.checkInCloses().toMinutes())
                .param("updatedBy", updatedBy)
                .update();
        changes.publishEvent(new AppointmentChanged());
    }

    @Override
    public List<Appointment> findFlagged() {
        return jdbc.sql("SELECT " + COLUMNS + " FROM appointments"
                        + " WHERE status = 'CONFIRMED' AND needs_reschedule ORDER BY start_at")
                .query(JdbcAppointmentRepository::map)
                .list();
    }

    @Override
    public List<Appointment> findAwaitingNewTime() {
        return jdbc.sql("SELECT " + COLUMNS + " FROM appointments"
                        + " WHERE (status = 'CONFIRMED' AND needs_reschedule) OR status = 'NOT_ATTENDED'")
                .query(JdbcAppointmentRepository::map)
                .list();
    }

    @Override
    public Map<UUID, ClinicCancellation> findClinicCancellations(Collection<UUID> appointmentIds) {
        return jdbc.sql("SELECT appointment_id, reason FROM appointment_history"
                        + " WHERE appointment_id IN (:ids) AND to_status = 'CANCELLED' AND actor_id = :clinic")
                .param("ids", appointmentIds)
                .param("clinic", ClinicCancellation.ACTOR)
                .query((row, index) -> Map.entry(row.getObject("appointment_id", UUID.class),
                        ClinicCancellation.valueOf(row.getString("reason"))))
                .list()
                .stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    @Override
    public List<Appointment> findUpcoming(UUID specialistId, Instant from, Instant to) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM appointments"
                        + " WHERE specialist_id = :specialistId AND status IN ('HELD', 'CONFIRMED')"
                        + " AND end_at > :from AND start_at < :to")
                .param("specialistId", specialistId)
                .param("from", Timestamp.from(from))
                .param("to", Timestamp.from(to))
                .query(JdbcAppointmentRepository::map)
                .list();
    }

    @Override
    public Optional<PaymentStatus> findPaymentStatus(UUID appointmentId) {
        return jdbc.sql("SELECT payment_status FROM appointments WHERE id = :id")
                .param("id", appointmentId)
                .query(String.class)
                .optional()
                .map(PaymentStatus::valueOf);
    }

    @Override
    public Map<UUID, PaymentStatus> findPaymentStatuses(Collection<UUID> appointmentIds) {
        return jdbc.sql("SELECT id, payment_status FROM appointments WHERE id IN (:ids)")
                .param("ids", appointmentIds)
                .query((row, index) -> Map.entry(row.getObject("id", UUID.class),
                        PaymentStatus.valueOf(row.getString("payment_status"))))
                .list()
                .stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    @Override
    public Instant holdLimit(UUID appointmentId, Duration total) {
        return jdbc.sql("SELECT created_at FROM appointments WHERE id = :id")
                .param("id", appointmentId)
                .query((row, index) -> instant(row, "created_at"))
                .single()
                .plus(total);
    }

    @Override
    @Transactional
    public void extendHold(UUID appointmentId, Instant expiresAt) {
        int updated = jdbc.sql("""
                UPDATE appointments SET hold_expires_at = :expiresAt, updated_at = now()
                WHERE id = :id AND status = 'HELD'
                """)
                .param("id", appointmentId)
                .param("expiresAt", Timestamp.from(expiresAt))
                .update();
        if (updated == 0) {
            throw new SlotUnavailableException(Code.APPOINTMENT_CHANGED, "The appointment changed in the meantime");
        }
        changes.publishEvent(new SlotHeld(expiresAt));
    }

    @Override
    public void publish(AppointmentEvent event) {
        enqueue(event);
    }

    @Override
    public void updatePaymentStatus(UUID appointmentId, PaymentStatus status) {
        int updated = jdbc.sql("UPDATE appointments SET payment_status = :status, updated_at = now() WHERE id = :id")
                .param("id", appointmentId)
                .param("status", status.name())
                .update();
        if (updated > 0) {
            changes.publishEvent(new AppointmentChanged());
        }
    }

    @Override
    public boolean registerEvent(UUID eventId) {
        return jdbc.sql("INSERT INTO processed_events (event_id) VALUES (:id) ON CONFLICT DO NOTHING")
                .param("id", eventId)
                .update() == 1;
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
        lockSchedules(hold);
        expireStaleHolds(now);
        requirePatientFree(hold);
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
            throw conflict(violation);
        }
        record(hold.id(), null, hold.status(), createdBy, null, null);
        changes.publishEvent(new AppointmentChanged());
        changes.publishEvent(new SlotHeld(hold.holdExpiresAt()));
    }

    @Override
    public Optional<Appointment> findByCheckInToken(UUID token) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM appointments WHERE check_in_token = :token")
                .param("token", token)
                .query(JdbcAppointmentRepository::map)
                .optional();
    }

    @Override
    public List<Appointment> findAwaitingCheckIn(Instant startedBefore) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM appointments"
                        + " WHERE status = 'CONFIRMED' AND start_at < :startedBefore")
                .param("startedBefore", Timestamp.from(startedBefore))
                .query(JdbcAppointmentRepository::map)
                .list();
    }

    @Override
    public List<Appointment> findStillWaiting(Instant startedBefore) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM appointments"
                        + " WHERE status = 'CHECKED_IN' AND start_at < :startedBefore")
                .param("startedBefore", Timestamp.from(startedBefore))
                .query(JdbcAppointmentRepository::map)
                .list();
    }

    @Override
    public List<Appointment> findStillInConsultation(Instant startedBefore) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM appointments"
                        + " WHERE status = 'IN_CONSULTATION' AND start_at < :startedBefore")
                .param("startedBefore", Timestamp.from(startedBefore))
                .query(JdbcAppointmentRepository::map)
                .list();
    }

    @Override
    public List<Appointment> findUpcomingForService(UUID serviceId, Instant from) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM appointments"
                        + " WHERE service_id = :serviceId"
                        + " AND (status = 'NOT_ATTENDED' OR (status IN ('HELD', 'CONFIRMED') AND end_at > :from))")
                .param("serviceId", serviceId)
                .param("from", Timestamp.from(from))
                .query(JdbcAppointmentRepository::map)
                .list();
    }

    @Override
    public List<TimeSlot> patientTakenSlots(UUID patientId, UUID movedId, Instant from, Instant to, Instant now) {
        return jdbc.sql("""
                SELECT start_at, end_at FROM appointments
                WHERE patient_id = :patientId AND CAST(id AS text) <> :movedId
                  AND end_at > :from AND start_at < :to
                  AND (status IN ('CONFIRMED', 'CHECKED_IN', 'IN_CONSULTATION')
                       OR (status = 'HELD' AND hold_expires_at > :now))
                """)
                .param("patientId", patientId)
                .param("movedId", String.valueOf(movedId))
                .param("from", Timestamp.from(from))
                .param("to", Timestamp.from(to))
                .param("now", Timestamp.from(now))
                .query((row, index) -> new TimeSlot(instant(row, "start_at"), instant(row, "end_at")))
                .list();
    }

    @Override
    public List<Appointment> findConfirmedStarting(Instant from, Instant to) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM appointments"
                        + " WHERE start_at >= :from AND start_at < :to AND check_in_token IS NOT NULL ORDER BY start_at")
                .param("from", Timestamp.from(from))
                .param("to", Timestamp.from(to))
                .query(JdbcAppointmentRepository::map)
                .list();
    }

    @Override
    public List<Appointment> findLiveHoldsByPatient(UUID patientId, Instant now) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM appointments WHERE patient_id = :patientId"
                        + " AND status = 'HELD' AND hold_expires_at > :now ORDER BY start_at")
                .param("patientId", patientId)
                .param("now", Timestamp.from(now))
                .query(JdbcAppointmentRepository::map)
                .list();
    }

    @Override
    public List<Appointment> findConfirmedByPatient(UUID patientId) {
        // Only a confirmed appointment gets a check-in token, so holds that went nowhere are left out.
        return jdbc.sql("SELECT " + COLUMNS + " FROM appointments"
                        + " WHERE patient_id = :patientId AND check_in_token IS NOT NULL ORDER BY start_at DESC")
                .param("patientId", patientId)
                .query(JdbcAppointmentRepository::map)
                .list();
    }

    @Override
    @Transactional
    public void update(Appointment before, Appointment after, UUID actorId, String reason) {
        lockSchedules(after);
        expireStaleHolds(Instant.now());
        if (!before.slot().equals(after.slot())) {
            requirePatientFree(after);
        }
        int updated;
        try {
            updated = jdbc.sql("""
                    UPDATE appointments
                    SET specialist_id = :specialistId, start_at = :startAt, end_at = :endAt, status = :status,
                        hold_expires_at = :holdExpiresAt, check_in_token = :token, checked_in_at = :checkedInAt,
                        needs_reschedule = :needsReschedule, reschedule_count = :rescheduleCount,
                        -- A hold given up without paying has nothing left pending.
                        payment_status = CASE WHEN status = 'HELD' AND :status = 'CANCELLED'
                            AND payment_status = 'PENDING' THEN 'CANCELLED' ELSE payment_status END,
                        updated_at = now(), version = version + 1
                    WHERE id = :id AND status = :previousStatus AND start_at = :previousStart
                      AND needs_reschedule = :previousNeedsReschedule
                    """)
                    .param("id", after.id())
                    .param("specialistId", after.specialistId())
                    .param("startAt", timestamp(after.slot().start()))
                    .param("endAt", timestamp(after.slot().end()))
                    .param("status", after.status().name())
                    .param("holdExpiresAt", timestamp(after.holdExpiresAt()))
                    .param("token", after.checkInToken())
                    .param("checkedInAt", timestamp(after.checkedInAt()))
                    .param("needsReschedule", after.needsReschedule())
                    .param("rescheduleCount", after.rescheduleCount())
                    .param("previousStatus", before.status().name())
                    .param("previousStart", timestamp(before.slot().start()))
                    .param("previousNeedsReschedule", before.needsReschedule())
                    .update();
        } catch (DataIntegrityViolationException violation) {
            throw conflict(violation);
        }
        if (updated == 0) {
            throw new SlotUnavailableException(Code.APPOINTMENT_CHANGED, "The appointment changed in the meantime");
        }
        boolean moved = !before.slot().start().equals(after.slot().start());
        record(after.id(), before.status(), after.status(), actorId, moved ? before.slot().start() : null, reason);
        AppointmentEvent.between(before, after, actorId).ifPresent(this::enqueue);
        changes.publishEvent(new AppointmentChanged());
    }

    @Override
    @Transactional
    public void expireStaleHolds(Instant now) {
        int expired = jdbc.sql("""
                WITH expired AS (
                    UPDATE appointments
                    SET status = 'EXPIRED', hold_expires_at = NULL,
                        payment_status = CASE payment_status WHEN 'PENDING' THEN 'CANCELLED' ELSE payment_status END, updated_at = now(), version = version + 1
                    WHERE status = 'HELD' AND hold_expires_at <= :now
                    RETURNING id
                )
                INSERT INTO appointment_history (id, appointment_id, from_status, to_status)
                SELECT gen_random_uuid(), id, 'HELD', 'EXPIRED' FROM expired
                """)
                .param("now", Timestamp.from(now))
                .update();
        if (expired > 0) {
            changes.publishEvent(new AppointmentChanged());
        }
    }

    /**
     * Makes the changes that compete for a specialist or a patient wait for each other until the transaction ends.
     * Without it, concurrent writes deadlock while the overlap constraints check one another.
     */
    private void lockSchedules(Appointment appointment) {
        // Always in the same order, so that two transactions never wait for each other's lock.
        Stream.of(appointment.specialistId(), appointment.patientId())
                .sorted()
                .forEach(id -> jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended(:id, 0))")
                        .param("id", id.toString())
                        .query((row, index) -> 0)
                        .list());
    }

    private void record(UUID appointmentId, AppointmentStatus from, AppointmentStatus to, UUID actorId,
                        Instant previousStart, String reason) {
        jdbc.sql("""
                INSERT INTO appointment_history (id, appointment_id, from_status, to_status, previous_start_at, reason,
                                                 actor_id)
                VALUES (:id, :appointmentId, :from, :to, :previousStart, :reason, :actorId)
                """)
                .param("id", UUID.randomUUID())
                .param("appointmentId", appointmentId)
                .param("from", from == null ? null : from.name())
                .param("to", to.name())
                .param("previousStart", timestamp(previousStart))
                .param("reason", reason)
                .param("actorId", actorId)
                .update();
    }

    /** Stored with the change, so an event is never lost while Kafka is down. */
    private void enqueue(AppointmentEvent event) {
        try {
            jdbc.sql("""
                    INSERT INTO outbox_events (id, topic, event_key, payload)
                    VALUES (:id, :topic, :key, CAST(:payload AS jsonb))
                    """)
                    .param("id", event.eventId())
                    .param("topic", MessagingConfig.APPOINTMENT_EVENTS_TOPIC)
                    .param("key", event.appointmentId().toString())
                    .param("payload", json.writeValueAsString(event))
                    .update();
        } catch (JsonProcessingException impossible) {
            throw new IllegalStateException("The event could not be written", impossible);
        }
    }

    /**
     * Asked before writing: when the patient's own appointment is with the same specialist, both constraints fail and
     * the database may name the specialist's, as if someone else had taken the time.
     */
    private void requirePatientFree(Appointment wanted) {
        jdbc.sql("""
                SELECT status FROM appointments
                WHERE patient_id = :patientId AND id <> :id AND start_at < :endAt AND end_at > :startAt
                  AND status IN ('HELD', 'CONFIRMED', 'CHECKED_IN', 'IN_CONSULTATION')
                LIMIT 1
                """)
                .param("patientId", wanted.patientId())
                .param("id", wanted.id())
                .param("startAt", Timestamp.from(wanted.slot().start()))
                .param("endAt", Timestamp.from(wanted.slot().end()))
                .query(String.class)
                .optional()
                .ifPresent(status -> {
                    throw AppointmentStatus.HELD.name().equals(status)
                            ? new SlotUnavailableException(Code.ALREADY_HOLDING, "The patient already has a slot on hold")
                            : new SlotUnavailableException(Code.PATIENT_OVERLAP,
                                    "The patient already has an appointment at that time");
                });
    }

    private static RuntimeException conflict(DataIntegrityViolationException violation) {
        String cause = violation.getMostSpecificCause().getMessage();
        return CONFLICTS.entrySet().stream()
                .filter(conflict -> cause.contains(conflict.getKey()))
                .findFirst()
                .<RuntimeException>map(conflict -> new SlotUnavailableException(conflict.getValue().code(),
                        conflict.getValue().getMessage()))
                .orElse(violation);
    }

    private static Timestamp timestamp(Instant value) {
        return value == null ? null : Timestamp.from(value);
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
