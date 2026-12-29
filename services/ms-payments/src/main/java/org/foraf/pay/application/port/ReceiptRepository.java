package org.foraf.pay.application.port;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.foraf.pay.domain.Movement;
import org.foraf.pay.domain.Receipt;

public interface ReceiptRepository {

    /** A movement whose receipt is not saved yet. It is recorded together with the movement. */
    record Missing(UUID paymentId, Movement.Type type) {
    }

    List<Missing> missing();

    long nextNumber();

    /** Keeps the first one issued with this identifier and returns it. */
    Receipt keep(Receipt receipt);

    void saved(Receipt receipt);

    Optional<Receipt> find(String receiptId);

    Optional<Receipt> findByCode(String verificationCode);
}
