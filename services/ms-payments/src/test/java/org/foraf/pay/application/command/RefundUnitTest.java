package org.foraf.pay.application.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.foraf.pay.application.port.PaymentGateway;
import org.foraf.pay.application.port.PaymentRepository;
import org.foraf.pay.domain.InvalidPaymentException;
import org.foraf.pay.domain.Movement;
import org.foraf.pay.domain.Payment;
import org.foraf.pay.domain.PaymentStatus;
import org.foraf.pay.domain.RefundCause;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class RefundUnitTest {

    private static final Instant NOW = Instant.now();

    private final PaymentRepository payments = mock(PaymentRepository.class);
    private final PaymentGateway gateway = mock(PaymentGateway.class);
    private final RefundHandler refunds = new RefundHandler(payments, gateway, Duration.ofDays(2));

    @Test
    void aCancellationAsksForTheWholeAmountBack() {
        Payment payment = holding(paidOnline());

        refunds.refundAppointment(payment.appointmentId(), RefundCause.PATIENT);

        Payment saved = saved();
        assertEquals(PaymentStatus.REFUND_PENDING, saved.status());
        assertEquals(RefundCause.PATIENT, saved.refundCause());
        assertEquals(payment.amountCents(), saved.amountCents());
    }

    @Test
    void aSecondCancellationChangesNothing() {
        Payment payment = holding(paidOnline().requestRefund(RefundCause.PATIENT, NOW));

        refunds.refundAppointment(payment.appointmentId(), RefundCause.CLINIC);

        verify(payments, never()).update(any(), any());
    }

    @Test
    void anOnlineRefundGoesThroughTheGatewayAndIsRecorded() {
        Payment payment = found(paidOnline().requestRefund(RefundCause.CLINIC, NOW));
        when(gateway.refund(payment)).thenReturn(true);

        refunds.issue(payment.id());

        ArgumentCaptor<Movement> movement = ArgumentCaptor.forClass(Movement.class);
        ArgumentCaptor<Payment> saved = ArgumentCaptor.forClass(Payment.class);
        verify(payments).update(saved.capture(), movement.capture());
        assertEquals(PaymentStatus.REFUNDED, saved.getValue().status());
        assertEquals(Movement.Type.REFUND, movement.getValue().type());
        assertEquals(payment.amountCents(), movement.getValue().amountCents());
    }

    @Test
    void aRefundTheGatewayHasNotFinishedStaysPending() {
        Payment payment = found(paidOnline().requestRefund(RefundCause.CLINIC, NOW));

        refunds.issue(payment.id());

        verify(payments, never()).update(any(), any());
    }

    @Test
    void pendingRefundsAreTriedAgainAndOneFailureDoesNotStopTheRest() {
        Payment failing = found(paidOnline().requestRefund(RefundCause.CLINIC, NOW));
        Payment working = found(paidOnline().requestRefund(RefundCause.CLINIC, NOW));
        when(payments.findPendingRefunds()).thenReturn(List.of(failing, working));
        when(gateway.refund(failing)).thenThrow(new IllegalStateException("down"));
        when(gateway.refund(working)).thenReturn(true);

        refunds.retryPending();

        assertEquals(PaymentStatus.REFUNDED, saved().status());
        assertEquals(working.id(), saved().id());
    }

    @Test
    void cashWaitsForReception() {
        Payment counter = found(Payment.atCounter(UUID.randomUUID(), UUID.randomUUID(), 1500, "USD",
                UUID.randomUUID(), NOW).requestRefund(RefundCause.CLINIC, NOW));

        refunds.issue(counter.id());

        verify(gateway, never()).refund(any());
    }

    @Test
    void aNoShowKeepsThePaymentPaidForTwoDaysFromTheAppointment() {
        Payment payment = holding(paidOnline());

        refunds.noShow(payment.appointmentId(), NOW);

        assertEquals(PaymentStatus.PAID, saved().status());
        assertEquals(NOW.plus(Duration.ofDays(2)), saved().refundDeadline());
    }

    @Test
    void theMoneyIsForfeitedOnlyWhenTheTimeToAskRanOut() {
        Payment waiting = paidOnline().awaitRefundRequest(NOW, NOW);
        assertThrows(InvalidPaymentException.class, () -> waiting.forfeit(NOW.minusSeconds(1)));
        when(payments.findRefundDeadlineBefore(any())).thenReturn(List.of(waiting));

        refunds.forfeitExpired();

        assertEquals(PaymentStatus.FORFEITED, saved().status());
    }

    @Test
    void onlyAPaidPaymentIsRefundedAndOnlyAReleasedOneCountsAsLate() {
        Payment processing = Payment.online(UUID.randomUUID(), UUID.randomUUID(), 1500, "USD", UUID.randomUUID(),
                NOW);
        assertThrows(InvalidPaymentException.class, () -> processing.requestRefund(RefundCause.CLINIC, NOW));
        assertThrows(InvalidPaymentException.class, () -> paidOnline().chargedAfterRelease(NOW));
    }

    private static Payment paidOnline() {
        return Payment.online(UUID.randomUUID(), UUID.randomUUID(), 1500, "USD", UUID.randomUUID(), NOW)
                .to(PaymentStatus.PAID, NOW);
    }

    private Payment found(Payment payment) {
        when(payments.findById(payment.id())).thenReturn(Optional.of(payment));
        return payment;
    }

    private Payment holding(Payment payment) {
        when(payments.findByAppointment(payment.appointmentId())).thenReturn(Optional.of(payment));
        return payment;
    }

    private Payment saved() {
        ArgumentCaptor<Payment> saved = ArgumentCaptor.forClass(Payment.class);
        verify(payments, org.mockito.Mockito.atLeastOnce()).update(saved.capture(), any());
        return saved.getValue();
    }
}
