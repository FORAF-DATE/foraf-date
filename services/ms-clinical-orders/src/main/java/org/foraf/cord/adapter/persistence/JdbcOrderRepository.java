package org.foraf.cord.adapter.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.foraf.cord.domain.ClinicalOrder;
import org.foraf.cord.domain.ConflictException;
import org.foraf.cord.domain.ExamCode;
import org.foraf.cord.domain.OrderFile;
import org.foraf.cord.domain.OrderStatus;
import org.foraf.cord.domain.OrderType;
import org.foraf.cord.usecase.port.OrderRepository;
import org.foraf.cord.usecase.port.PatientChoices;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcOrderRepository implements OrderRepository, PatientChoices {

    private final JdbcClient jdbc;

    JdbcOrderRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void insert(ClinicalOrder order) {
        jdbc.sql("""
                INSERT INTO clinical_orders (id, appointment_id, patient_id, patient_name, specialist_id,
                    specialist_name, order_type, exam_code, description, status, verification_code, idempotency_key,
                    version, created_at, updated_at)
                VALUES (:id, :appointment, :patient, :patientName, :specialist, :specialistName, :type, :exam,
                    :description, :status, :code, :key, 0, :created, :created)
                """)
                .param("id", order.id()).param("appointment", order.appointmentId())
                .param("patient", order.patientId()).param("patientName", order.patientName())
                .param("specialist", order.specialistId()).param("specialistName", order.specialistName())
                .param("type", order.type().name())
                .param("exam", order.examCode() == null ? null : order.examCode().name())
                .param("description", order.description()).param("status", order.status().name())
                .param("code", order.verificationCode()).param("key", order.idempotencyKey())
                .param("created", Timestamp.from(order.createdAt()))
                .update();
    }

    @Override
    public ClinicalOrder update(ClinicalOrder order) {
        int changed = jdbc.sql("""
                UPDATE clinical_orders SET status = :status, return_reason = :returned, cancel_reason = :cancelled,
                    cancelled_by = :canceller, reviewed_by = :reviewer, reviewed_at = :reviewed,
                    version = version + 1, updated_at = :updated
                WHERE id = :id AND version = :version
                """)
                .param("status", order.status().name()).param("returned", order.returnReason())
                .param("cancelled", order.cancelReason()).param("canceller", order.cancelledBy())
                .param("reviewer", order.reviewedBy()).param("reviewed", timestamp(order.reviewedAt()))
                .param("updated", timestamp(order.updatedAt())).param("id", order.id())
                .param("version", order.version())
                .update();
        if (changed == 0) {
            throw new ConflictException("The order changed; open it again");
        }
        return find(order.id()).orElseThrow();
    }

    @Override
    public void savePdfKey(UUID orderId, String key) {
        jdbc.sql("UPDATE clinical_orders SET pdf_s3_key = :key WHERE id = :id").param("key", key)
                .param("id", orderId).update();
    }

    @Override
    public Optional<ClinicalOrder> find(UUID id) {
        return jdbc.sql("SELECT * FROM clinical_orders WHERE id = :id").param("id", id)
                .query(JdbcOrderRepository::order).optional();
    }

    @Override
    public Optional<ClinicalOrder> findByVerificationCode(String code) {
        return jdbc.sql("SELECT * FROM clinical_orders WHERE verification_code = :code").param("code", code)
                .query(JdbcOrderRepository::order).optional();
    }

    @Override
    public Optional<ClinicalOrder> findByIssueKey(UUID specialistId, String idempotencyKey) {
        return jdbc.sql("SELECT * FROM clinical_orders WHERE specialist_id = :specialist AND idempotency_key = :key")
                .param("specialist", specialistId).param("key", idempotencyKey)
                .query(JdbcOrderRepository::order).optional();
    }

    @Override
    public List<ClinicalOrder> ofPatient(UUID patientId) {
        return jdbc.sql("SELECT * FROM clinical_orders WHERE patient_id = :patient ORDER BY created_at DESC")
                .param("patient", patientId).query(JdbcOrderRepository::order).list();
    }

    @Override
    public List<ClinicalOrder> pendingReview(UUID specialistId) {
        return jdbc.sql("""
                SELECT o.* FROM clinical_orders o
                WHERE o.status = 'UPLOADED' AND (o.specialist_id = :specialist OR EXISTS (
                    SELECT 1 FROM patient_appointments a
                    WHERE a.patient_id = o.patient_id AND a.specialist_id = :specialist AND a.active))
                ORDER BY o.updated_at
                """)
                .param("specialist", specialistId).query(JdbcOrderRepository::order).list();
    }

    @Override
    public boolean record(UUID appointmentId, UUID patientId, UUID specialistId, Instant startAt, boolean active,
                          Instant occurredAt) {
        return jdbc.sql("""
                INSERT INTO patient_appointments (appointment_id, patient_id, specialist_id, start_at, active,
                    occurred_at)
                VALUES (:appointment, :patient, :specialist, :start, :active, :occurred)
                ON CONFLICT (appointment_id) DO UPDATE SET specialist_id = excluded.specialist_id,
                    start_at = excluded.start_at, active = excluded.active, occurred_at = excluded.occurred_at
                WHERE patient_appointments.occurred_at < excluded.occurred_at
                """)
                .param("appointment", appointmentId).param("patient", patientId).param("specialist", specialistId)
                .param("start", Timestamp.from(startAt)).param("active", active)
                .param("occurred", Timestamp.from(occurredAt))
                .update() > 0;
    }

    @Override
    public void addFile(OrderFile file) {
        jdbc.sql("""
                INSERT INTO order_files (id, order_id, s3_key, file_name, content_type, size_bytes, created_at)
                VALUES (:id, :order, :key, :name, :type, :size, :created)
                """)
                .param("id", file.id()).param("order", file.orderId()).param("key", file.storageKey())
                .param("name", file.fileName()).param("type", file.contentType()).param("size", file.sizeBytes())
                .param("created", Timestamp.from(file.createdAt()))
                .update();
    }

    @Override
    public void confirmFile(UUID fileId, Instant at) {
        jdbc.sql("UPDATE order_files SET confirmed_at = :at WHERE id = :id").param("at", Timestamp.from(at))
                .param("id", fileId).update();
    }

    @Override
    public void deleteFile(UUID fileId) {
        jdbc.sql("DELETE FROM order_files WHERE id = :id").param("id", fileId).update();
    }

    @Override
    public List<OrderFile> files(UUID orderId) {
        return jdbc.sql("SELECT * FROM order_files WHERE order_id = :order ORDER BY created_at")
                .param("order", orderId).query(JdbcOrderRepository::file).list();
    }

    @Override
    public List<OrderFile> unconfirmedBefore(Instant limit) {
        return jdbc.sql("SELECT * FROM order_files WHERE confirmed_at IS NULL AND created_at < :limit LIMIT 100")
                .param("limit", Timestamp.from(limit)).query(JdbcOrderRepository::file).list();
    }

    private static ClinicalOrder order(ResultSet row, int index) throws SQLException {
        String exam = row.getString("exam_code");
        return new ClinicalOrder(row.getObject("id", UUID.class), row.getObject("appointment_id", UUID.class),
                row.getObject("patient_id", UUID.class), row.getString("patient_name"),
                row.getObject("specialist_id", UUID.class), row.getString("specialist_name"),
                OrderType.valueOf(row.getString("order_type")), exam == null ? null : ExamCode.valueOf(exam),
                row.getString("description"), OrderStatus.valueOf(row.getString("status")),
                row.getString("verification_code"), row.getString("pdf_s3_key"), row.getString("idempotency_key"),
                row.getString("return_reason"), row.getString("cancel_reason"),
                row.getObject("cancelled_by", UUID.class), row.getObject("reviewed_by", UUID.class),
                instant(row, "reviewed_at"), row.getLong("version"), instant(row, "created_at"),
                instant(row, "updated_at"));
    }

    private static OrderFile file(ResultSet row, int index) throws SQLException {
        return new OrderFile(row.getObject("id", UUID.class), row.getObject("order_id", UUID.class),
                row.getString("s3_key"), row.getString("file_name"), row.getString("content_type"),
                row.getLong("size_bytes"), instant(row, "created_at"), instant(row, "confirmed_at"));
    }

    private static Instant instant(ResultSet row, String column) throws SQLException {
        Timestamp value = row.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    private static Timestamp timestamp(Instant value) {
        return value == null ? null : Timestamp.from(value);
    }
}
