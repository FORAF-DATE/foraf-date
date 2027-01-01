package org.foraf.cord.adapter.web;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.foraf.cord.domain.ClinicalOrder;
import org.foraf.cord.usecase.QueryOrders;

/** What a client sees of an order: no storage keys, verification secrets beyond its own, or internal keys. */
record OrderView(UUID id, UUID appointmentId, UUID patientId, String patientName, UUID specialistId,
                 String specialistName, String type, String examCode, String description, String status,
                 String returnReason, String cancelReason, String verificationCode, long version, Instant createdAt,
                 Instant updatedAt, List<FileView> files) {

    record FileView(UUID id, String fileName, String contentType, long sizeBytes) {
    }

    static OrderView of(QueryOrders.Detail detail) {
        ClinicalOrder order = detail.order();
        return new OrderView(order.id(), order.appointmentId(), order.patientId(), order.patientName(),
                order.specialistId(), order.specialistName(), order.type().name(),
                order.examCode() == null ? null : order.examCode().name(), order.description(), order.status().name(),
                order.returnReason(), order.cancelReason(), order.verificationCode(), order.version(),
                order.createdAt(), order.updatedAt(), detail.files().stream()
                .map(file -> new FileView(file.id(), file.fileName(), file.contentType(), file.sizeBytes()))
                .toList());
    }
}
