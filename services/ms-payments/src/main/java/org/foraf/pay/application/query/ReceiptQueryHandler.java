package org.foraf.pay.application.query;

import java.util.Optional;
import java.util.UUID;
import org.foraf.pay.application.port.PaymentNotFoundException;
import org.foraf.pay.application.port.PaymentRepository;
import org.foraf.pay.application.port.ReceiptRepository;
import org.foraf.pay.application.port.ReceiptStore;
import org.foraf.pay.domain.Movement;
import org.foraf.pay.domain.Payment;
import org.foraf.pay.domain.PaymentStatus;
import org.foraf.pay.domain.Receipt;
import org.springframework.stereotype.Service;

@Service
public class ReceiptQueryHandler {

    /** @param refunded the money it proves was given back */
    public record Verified(Receipt receipt, boolean refunded) {
    }

    private final ReceiptRepository receipts;
    private final ReceiptStore store;
    private final PaymentRepository payments;

    public ReceiptQueryHandler(ReceiptRepository receipts, ReceiptStore store, PaymentRepository payments) {
        this.receipts = receipts;
        this.store = store;
        this.payments = payments;
    }

    /**
     * Empty while it is being generated.
     *
     * @param patientId the caller when they are a patient, who only reaches their own; null for staff
     */
    public Optional<Receipt> receipt(UUID paymentId, Movement.Type type, UUID patientId) {
        Payment payment = payments.findById(paymentId)
                .filter(found -> patientId == null || found.patientId().equals(patientId))
                .filter(found -> hasMoved(found.status(), type))
                .orElseThrow(() -> new PaymentNotFoundException("The receipt does not exist"));
        return receipts.find(Receipt.idOf(payment.id(), type));
    }

    public Optional<byte[]> pdf(UUID paymentId, Movement.Type type, UUID patientId) {
        return receipt(paymentId, type, patientId).flatMap(receipt -> store.pdf(receipt.id()));
    }

    public Verified verify(String verificationCode) {
        Receipt receipt = receipts.findByCode(verificationCode)
                .orElseThrow(() -> new PaymentNotFoundException("The receipt does not exist"));
        boolean refunded = payments.findById(receipt.paymentId()).orElseThrow().status() == PaymentStatus.REFUNDED;
        return new Verified(receipt, refunded);
    }

    private static boolean hasMoved(PaymentStatus status, Movement.Type type) {
        return switch (status) {
            case PAID, REFUND_PENDING, FORFEITED -> type == Movement.Type.CHARGE;
            case REFUNDED -> true;
            default -> false;
        };
    }
}
