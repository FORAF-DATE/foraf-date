package org.foraf.pay.adapter.in.startup;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.foraf.pay.application.port.Appointments;
import org.foraf.pay.application.port.PaymentGateway;
import org.foraf.pay.application.port.PaymentRepository;
import org.foraf.pay.application.port.StandardPrice;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;

/** The service starts even if a dependency is not there yet, and every one is still tried. */
class WarmUpUnitTest {

    @Test
    void triesEveryDependencyEvenWhenOneFails() {
        PaymentRepository payments = mock(PaymentRepository.class);
        Appointments appointments = mock(Appointments.class);
        StandardPrice prices = mock(StandardPrice.class);
        PaymentGateway gateway = mock(PaymentGateway.class);
        when(payments.findByAppointment(any())).thenThrow(new IllegalStateException("not yet"));

        new WarmUp(payments, appointments, prices, gateway).run(new DefaultApplicationArguments());

        verify(appointments).payability(any());
        verify(prices).current(anyString());
        verify(gateway).state(anyString());
    }
}
