package org.foraf.pay.application.command;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.foraf.pay.application.port.PaymentGateway;
import org.foraf.pay.application.port.PaymentRepository;
import org.foraf.pay.domain.Movement;
import org.foraf.pay.domain.Payment;
import org.foraf.pay.domain.PaymentStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Settles online payments, whether the gateway notifies or has to be asked. Only a payment still waiting changes, so
 * a repeated notice does nothing.
 */
@Service
public class PaymentResolutionHandler {

    private static final Logger log = LoggerFactory.getLogger(PaymentResolutionHandler.class);

    private final PaymentRepository payments;
    private final PaymentGateway gateway;
    private final RefundHandler refunds;
    private final Duration timeout;
    private final Clock clock = Clock.systemUTC();

    public PaymentResolutionHandler(PaymentRepository payments, PaymentGateway gateway, RefundHandler refunds,
                                    @Value("${pay.payment-timeout}") Duration timeout) {
        this.payments = payments;
        this.gateway = gateway;
        this.refunds = refunds;
        this.timeout = timeout;
    }

    public void notified(PaymentGateway.Notice notice) {
        Payment payment = payments.findById(notice.paymentId())
                .filter(found -> Objects.equals(found.providerPaymentId(), notice.reference()))
                .orElse(null);
        if (payment == null) {
            log.warn("A gateway notice does not match any payment: {}", notice.reference());
            return;
        }
        if (notice.state() == PaymentGateway.State.REFUNDED) {
            refunds.completed(payment);
        } else {
            settle(payment, notice.state());
        }
    }

    /** The patient gives the attempt up; if the money had already been taken, the payment counts as paid. */
    public Payment abandon(Payment payment) {
        if (payment.status() == PaymentStatus.PROCESSING) {
            if (payment.providerPaymentId() == null) {
                close(payment, PaymentStatus.CANCELLED);
            } else if (gateway.cancel(payment.providerPaymentId()) == PaymentGateway.State.SUCCEEDED) {
                paid(payment);
            } else {
                close(payment, PaymentStatus.CANCELLED);
            }
        }
        return payments.findById(payment.id()).orElseThrow();
    }

    /** An attempt whose secret never reached the client: nothing can have been paid, and it stays pending. */
    public void discard(Payment payment) {
        release(payment);
    }

    /** For a payment the gateway never notified about, or one nobody finished. */
    public void reconcile(UUID paymentId) {
        Payment payment = payments.findById(paymentId).orElse(null);
        if (payment == null || payment.status() != PaymentStatus.PROCESSING) {
            return;
        }
        boolean abandoned = !payment.createdAt().plus(timeout).isAfter(clock.instant());
        if (payment.providerPaymentId() == null) {
            // The client never received the secret of the attempt, so it cannot have paid.
            if (abandoned) {
                close(payment, PaymentStatus.CANCELLED);
            }
            return;
        }
        PaymentGateway.State state = gateway.state(payment.providerPaymentId());
        if (state != PaymentGateway.State.OPEN) {
            settle(payment, state);
        } else if (abandoned) {
            abandon(payment);
        }
    }

    private void settle(Payment payment, PaymentGateway.State state) {
        if (payment.status() != PaymentStatus.PROCESSING) {
            if (state == PaymentGateway.State.SUCCEEDED && (payment.status() == PaymentStatus.PENDING
                    || payment.status() == PaymentStatus.CANCELLED)) {
                log.warn("Money was taken for the released payment {}: it is refunded", payment.id());
                Instant now = clock.instant();
                Payment late = payment.chargedAfterRelease(now);
                payments.update(late, Movement.lateCharge(late, late.registeredBy(), now));
            }
            return;
        }
        switch (state) {
            case SUCCEEDED -> paid(payment);
            // Cancelled first, so that nobody can pay on an attempt that was given up.
            case FAILED, CANCELLED -> {
                if (gateway.cancel(payment.providerPaymentId()) == PaymentGateway.State.SUCCEEDED) {
                    paid(payment);
                } else {
                    release(payment);
                }
            }
            // A refund is only ever notified, and handled before reaching here.
            case OPEN, REFUNDED -> {
            }
        }
    }

    private void paid(Payment payment) {
        Instant now = clock.instant();
        Payment paid = payment.to(PaymentStatus.PAID, now);
        payments.update(paid, Movement.charge(paid, paid.registeredBy(), now));
    }

    private void release(Payment payment) {
        close(payment, PaymentStatus.CANCELLED);
    }

    private void close(Payment payment, PaymentStatus status) {
        payments.update(payment.to(status, clock.instant()), null);
    }
}
