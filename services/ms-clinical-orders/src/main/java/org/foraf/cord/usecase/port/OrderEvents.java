package org.foraf.cord.usecase.port;

import java.util.UUID;
import org.foraf.cord.domain.ClinicalOrder;

/** Written in the same transaction as the change it tells about. It carries identifiers only. */
public interface OrderEvents {

    String ISSUED = "order.issued";
    String RESULT_UPLOADED = "order.result-uploaded";
    String RESULT_RETURNED = "order.result-returned";
    String REVIEWED = "order.reviewed";
    String CANCELLED = "order.cancelled";
    String RESULT_PENDING = "order.result-pending";
    String FILES_CHANGED = "order.files-changed";

    void add(String type, ClinicalOrder order);

    /** For an ophthalmologist the patient has just chosen. */
    void addFor(String type, ClinicalOrder order, UUID specialistId);
}
