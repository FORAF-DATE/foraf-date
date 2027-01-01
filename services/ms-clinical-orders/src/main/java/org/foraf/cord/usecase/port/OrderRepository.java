package org.foraf.cord.usecase.port;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.foraf.cord.domain.ClinicalOrder;
import org.foraf.cord.domain.OrderFile;

public interface OrderRepository {

    void insert(ClinicalOrder order);

    /** Fails with a conflict when the order changed since it was read. Returns it with its new version. */
    ClinicalOrder update(ClinicalOrder order);

    void savePdfKey(UUID orderId, String key);

    Optional<ClinicalOrder> find(UUID id);

    Optional<ClinicalOrder> findByVerificationCode(String code);

    Optional<ClinicalOrder> findByIssueKey(UUID specialistId, String idempotencyKey);

    List<ClinicalOrder> ofPatient(UUID patientId);

    /** Uploaded results of the orders the specialist issued and of the patients who chose them. */
    List<ClinicalOrder> pendingReview(UUID specialistId);

    void addFile(OrderFile file);

    void confirmFile(UUID fileId, Instant at);

    void deleteFile(UUID fileId);

    List<OrderFile> files(UUID orderId);

    List<OrderFile> unconfirmedBefore(Instant limit);
}
