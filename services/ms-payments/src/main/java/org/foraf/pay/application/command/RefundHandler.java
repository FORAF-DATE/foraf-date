package org.foraf.pay.application.command;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.foraf.pay.application.port.PaymentGateway;
import org.foraf.pay.application.port.PaymentNotFoundException;
import org.foraf.pay.application.port.PaymentRepository;
import org.foraf.pay.domain.Movement;
import org.foraf.pay.domain.Payment;
import org.foraf.pay.domain.PaymentMethod;
import org.foraf.pay.domain.PaymentStatus;
import org.foraf.pay.domain.RefundCause;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Gives money back, or keeps it after a no-show. Every step starts from one status only, so repeating it does nothing
 * and nothing is refunded twice.
 */
@Service
public class RefundHandler {

    private static final Logger log = LoggerFactory.getLogger(RefundHandler.class);

    private final PaymentRepository payments;
    private final PaymentGateway gateway;
    private final Duration window;
    private final Clock clock = Clock.systemUTC();

    public RefundHandler(PaymentRepository payments, PaymentGateway gateway,
                         @Value("${pay.refund-window}") Duration window) {
        this.payments = payments;
        this.gateway = gateway;
        this.window = window;
    }

    /** The appointment will not take place, or never took the money. */
    public void refundAppointment(UUID appointmentId, RefundCause cause) {
        paid(appointmentId).ifPresent(payment ->
                payments.update(payment.requestRefund(cause, clock.instant()), null));
    }

    /** @param startAt the time of the missed appointment, from which the window counts */
    public void noShow(UUID appointmentId, Instant startAt) {
        paid(appointmentId).filter(payment -> payment.refund().deadline() == null).ifPresent(payment ->
                payments.update(payment.awaitRefundRequest(startAt.plus(window), clock.instant()), null));
    }

    /** An online payment then goes back by itself; cash waits for the patient at reception. */
    public Payment authorize(UUID paymentId, UUID administrator, String reason) {
        Payment authorized = required(paymentId).authorizeRefund(administrator, reason.strip(), clock.instant());
        payments.update(authorized, null);
        return authorized;
    }

    public Payment deliver(UUID paymentId, UUID staff) {
        Instant now = clock.instant();
        Payment delivered = required(paymentId).deliverRefund(staff, now);
        payments.update(delivered, Movement.refund(delivered, staff, now));
        return delivered;
    }

    /** Sends a pending online refund to the gateway; cash is handed out at reception instead. */
    public void issue(UUID paymentId) {
        payments.findById(paymentId).filter(RefundHandler::pendingOnline).ifPresent(payment -> {
            if (gateway.refund(payment)) {
                completed(payment);
            }
        });
    }

    /** Tries again the refunds that did not go through, so they finish once the gateway is back. */
    public void retryPending() {
        for (Payment payment : payments.findPendingRefunds()) {
            try {
                issue(payment.id());
            } catch (RuntimeException failure) {
                log.warn("Payment {} could not be refunded yet", payment.id(), failure);
            }
        }
    }

    /** The gateway gave the money back. */
    public void completed(Payment payment) {
        if (pendingOnline(payment)) {
            Instant now = clock.instant();
            Payment refunded = payment.to(PaymentStatus.REFUNDED, now);
            payments.update(refunded, Movement.refund(refunded, refunded.registeredBy(), now));
        }
    }

    /** One payment that cannot be closed now does not stop the others. */
    public void forfeitExpired() {
        Instant now = clock.instant();
        for (Payment payment : payments.findRefundDeadlineBefore(now)) {
            try {
                payments.update(payment.forfeit(now), null);
            } catch (RuntimeException failure) {
                log.warn("Payment {} could not be forfeited yet", payment.id(), failure);
            }
        }
    }

    private Payment required(UUID paymentId) {
        return payments.findById(paymentId)
                .orElseThrow(() -> new PaymentNotFoundException("The payment does not exist"));
    }

    private Optional<Payment> paid(UUID appointmentId) {
        return payments.findByAppointment(appointmentId).filter(found -> found.status() == PaymentStatus.PAID);
    }

    private static boolean pendingOnline(Payment payment) {
        return payment.method() == PaymentMethod.ONLINE && payment.status() == PaymentStatus.REFUND_PENDING;
    }
}
