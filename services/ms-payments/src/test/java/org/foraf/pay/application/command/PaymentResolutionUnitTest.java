package org.foraf.pay.application.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.foraf.pay.application.port.PaymentGateway;
import org.foraf.pay.application.port.PaymentGateway.State;
import org.foraf.pay.application.port.PaymentRepository;
import org.foraf.pay.domain.Movement;
import org.foraf.pay.domain.Payment;
import org.foraf.pay.domain.PaymentStatus;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class PaymentResolutionUnitTest {

    private final PaymentRepository payments = mock(PaymentRepository.class);
    private final PaymentGateway gateway = mock(PaymentGateway.class);
    private final PaymentResolutionHandler handler =
            new PaymentResolutionHandler(payments, gateway, mock(RefundHandler.class), Duration.ofMinutes(10));

    @Test
    void aSuccessfulNoticePaysAndRecordsTheCharge() {
        Payment payment = stored(Instant.now(), "pi_1");

        handler.notified(new PaymentGateway.Notice(payment.id(), "pi_1", State.SUCCEEDED));

        assertEquals(PaymentStatus.PAID, saved().status());
    }

    @Test
    void aRejectedCardCancelsTheAttemptBeforeReleasingIt() {
        Payment payment = stored(Instant.now(), "pi_1");
        when(gateway.cancel("pi_1")).thenReturn(State.CANCELLED);

        handler.notified(new PaymentGateway.Notice(payment.id(), "pi_1", State.FAILED));

        verify(gateway).cancel("pi_1");
        assertEquals(PaymentStatus.CANCELLED, saved().status());
    }

    @Test
    void anAbandonedAttemptThatWasActuallyChargedCountsAsPaid() {
        Payment payment = stored(Instant.now().minus(Duration.ofMinutes(11)), "pi_1");
        when(gateway.state("pi_1")).thenReturn(State.OPEN);
        when(gateway.cancel("pi_1")).thenReturn(State.SUCCEEDED);

        handler.reconcile(payment.id());

        assertEquals(PaymentStatus.PAID, saved().status());
    }

    @Test
    void aRecentOpenAttemptIsLeftAlone() {
        Payment payment = stored(Instant.now(), "pi_1");
        when(gateway.state("pi_1")).thenReturn(State.OPEN);

        handler.reconcile(payment.id());

        verify(gateway, never()).cancel(any());
        verify(payments, never()).update(any(), any());
    }

    @Test
    void anOldAttemptThatNeverReachedTheGatewayIsReleased() {
        Payment payment = stored(Instant.now().minus(Duration.ofMinutes(11)), null);

        handler.reconcile(payment.id());

        assertEquals(PaymentStatus.CANCELLED, saved().status());
    }

    @Test
    void anUnknownOrAlreadySettledNoticeChangesNothing() {
        Payment payment = stored(Instant.now(), "pi_1");

        handler.notified(new PaymentGateway.Notice(payment.id(), "pi_other", State.SUCCEEDED));
        when(payments.findById(payment.id()))
                .thenReturn(Optional.of(payment.to(PaymentStatus.PAID, Instant.now())));
        handler.notified(new PaymentGateway.Notice(payment.id(), "pi_1", State.SUCCEEDED));

        verify(payments, never()).update(any(), any());
    }

    private Payment stored(Instant createdAt, String reference) {
        Payment payment = Payment.online(UUID.randomUUID(), UUID.randomUUID(), 1500, "USD", UUID.randomUUID(),
                createdAt);
        if (reference != null) {
            payment = payment.withProviderPaymentId(reference, createdAt);
        }
        when(payments.findById(payment.id())).thenReturn(Optional.of(payment));
        return payment;
    }

    private Payment saved() {
        ArgumentCaptor<Payment> payment = ArgumentCaptor.forClass(Payment.class);
        verify(payments).update(payment.capture(), org.mockito.ArgumentMatchers.<Movement>any());
        return payment.getValue();
    }
}
