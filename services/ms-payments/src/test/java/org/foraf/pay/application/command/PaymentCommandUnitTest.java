package org.foraf.pay.application.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.foraf.pay.application.port.Appointments;
import org.foraf.pay.application.port.PaymentGateway;
import org.foraf.pay.application.port.PaymentRepository;
import org.foraf.pay.application.port.StandardPrice;
import org.foraf.pay.domain.Payment;
import org.foraf.pay.application.port.PaymentConflictException;
import org.foraf.pay.domain.PaymentStatus;
import org.junit.jupiter.api.Test;

/** Asking again for an attempt that is still being processed. */
class PaymentCommandUnitTest {

    private final PaymentRepository payments = mock(PaymentRepository.class);
    private final PaymentGateway gateway = mock(PaymentGateway.class);
    private final PaymentResolutionHandler resolution = mock(PaymentResolutionHandler.class);
    private final PaymentCommandHandler handler = new PaymentCommandHandler(payments, gateway,
            mock(Appointments.class), mock(StandardPrice.class), resolution);

    private final UUID appointment = UUID.randomUUID();
    private final UUID patient = UUID.randomUUID();
    private final Payment attempt = Payment.online(appointment, patient, 1500, "USD", patient, Instant.now())
            .withProviderPaymentId("pi_1", Instant.now());

    private PaymentCommandHandler.Started start() {
        when(payments.findByAppointment(appointment)).thenReturn(Optional.of(attempt));
        return handler.startOnline(appointment, "key", new PaymentCommandHandler.Caller(patient, "token"));
    }

    @Test
    void showsNoFormForAChargeTheGatewayHadNotReportedYet() {
        when(payments.findById(attempt.id()))
                .thenReturn(Optional.of(attempt.to(PaymentStatus.PAID, Instant.now())));

        assertThrows(PaymentConflictException.class, this::start);

        verify(resolution).reconcile(attempt.id());
        verify(gateway, never()).open(any());
    }

    @Test
    void continuesTheAttemptThatIsStillOpen() {
        when(payments.findById(attempt.id())).thenReturn(Optional.of(attempt));
        when(gateway.open(attempt)).thenReturn(new PaymentGateway.Attempt("pi_1", "secret"));
        doThrow(new IllegalStateException("gateway down")).when(resolution).reconcile(attempt.id());

        assertEquals("secret", start().clientSecret());
    }
}
