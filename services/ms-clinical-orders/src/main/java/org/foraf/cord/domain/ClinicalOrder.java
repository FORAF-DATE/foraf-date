package org.foraf.cord.domain;

import java.time.Instant;
import java.util.UUID;

/** The order is the only one that decides which change of state is allowed. */
public record ClinicalOrder(UUID id, UUID appointmentId, UUID patientId, String patientName, UUID specialistId,
                            String specialistName, OrderType type, ExamCode examCode, String description,
                            OrderStatus status, String verificationCode, String pdfKey, String idempotencyKey,
                            String returnReason, String cancelReason, UUID cancelledBy, UUID reviewedBy,
                            Instant reviewedAt, long version, Instant createdAt, Instant updatedAt) {

    public static ClinicalOrder issue(UUID appointmentId, UUID patientId, String patientName, UUID specialistId,
                                      String specialistName, OrderType type, ExamCode examCode, String description,
                                      String verificationCode, String idempotencyKey, Instant now) {
        return new ClinicalOrder(UUID.randomUUID(), appointmentId, patientId, patientName, specialistId,
                specialistName, type, type.examCode(examCode), description, OrderStatus.ISSUED, verificationCode,
                null, idempotencyKey, null, null, null, null, null, 0, now, now);
    }

    public ClinicalOrder cancel(UUID specialist, String reason, Instant now) {
        require(status == OrderStatus.ISSUED, "Only an order without results can be cancelled");
        return changed(OrderStatus.CANCELLED, returnReason, reason, specialist, reviewedBy, reviewedAt, now);
    }

    public void requireAcceptsFiles() {
        require(status != OrderStatus.REVIEWED && status != OrderStatus.CANCELLED,
                "This order no longer accepts files");
    }

    public ClinicalOrder resultUploaded(Instant now) {
        requireAcceptsFiles();
        return changed(OrderStatus.UPLOADED, returnReason, cancelReason, cancelledBy, reviewedBy, reviewedAt, now);
    }

    /** After a file is removed; without any left, the order waits again. */
    public ClinicalOrder fileRemoved(int remaining, Instant now) {
        requireAcceptsFiles();
        OrderStatus next = remaining > 0 ? status
                : returnReason == null ? OrderStatus.ISSUED : OrderStatus.RETURNED;
        return changed(next, returnReason, cancelReason, cancelledBy, reviewedBy, reviewedAt, now);
    }

    public ClinicalOrder returnResult(String reason, Instant now) {
        require(status == OrderStatus.UPLOADED, "Only an uploaded result can be returned");
        return changed(OrderStatus.RETURNED, reason, cancelReason, cancelledBy, reviewedBy, reviewedAt, now);
    }

    public ClinicalOrder review(UUID specialist, Instant now) {
        require(status == OrderStatus.UPLOADED, "Only an uploaded result can be reviewed");
        return changed(OrderStatus.REVIEWED, returnReason, cancelReason, cancelledBy, specialist, now, now);
    }

    /** What the public check shows of the patient. */
    public String patientInitials() {
        StringBuilder initials = new StringBuilder();
        for (String word : patientName.trim().split("\\s+")) {
            if (!word.isEmpty()) {
                initials.append(Character.toUpperCase(word.charAt(0))).append('.');
            }
        }
        return initials.toString();
    }

    private static void require(boolean allowed, String otherwise) {
        if (!allowed) {
            throw new ConflictException(otherwise);
        }
    }

    private ClinicalOrder changed(OrderStatus next, String returned, String cancelled, UUID canceller, UUID reviewer,
                                  Instant reviewed, Instant now) {
        return new ClinicalOrder(id, appointmentId, patientId, patientName, specialistId, specialistName, type,
                examCode, description, next, verificationCode, pdfKey, idempotencyKey, returned, cancelled,
                canceller, reviewer, reviewed, version, createdAt, now);
    }
}
