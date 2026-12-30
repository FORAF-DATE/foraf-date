package org.foraf.pay.adapter.in.startup;

import java.util.UUID;
import org.foraf.pay.application.port.Appointments;
import org.foraf.pay.application.port.PaymentGateway;
import org.foraf.pay.application.port.PaymentRepository;
import org.foraf.pay.application.port.StandardPrice;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * The first call to each dependency loads classes and opens connections, which made the first payment after a start
 * take over ten seconds. It is paid here, with reads that find nothing and change nothing.
 */
@Component
public class WarmUp implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(WarmUp.class);
    private static final String NOBODY = "warm-up";

    private final PaymentRepository payments;
    private final Appointments appointments;
    private final StandardPrice prices;
    private final PaymentGateway gateway;

    public WarmUp(PaymentRepository payments, Appointments appointments, StandardPrice prices, PaymentGateway gateway) {
        this.payments = payments;
        this.appointments = appointments;
        this.prices = prices;
        this.gateway = gateway;
    }

    @Override
    public void run(ApplicationArguments arguments) {
        UUID none = new UUID(0, 0);
        touch("database", () -> payments.findByAppointment(none));
        touch("appointments", () -> appointments.payability(none));
        // Refused without a user, after the connection is open.
        touch("catalog", () -> prices.current(NOBODY));
        touch("gateway", () -> gateway.state(NOBODY));
    }

    private static void touch(String dependency, Runnable call) {
        try {
            call.run();
        } catch (RuntimeException expected) {
            log.debug("Warm-up of {} ended with {}", dependency, expected.toString());
        }
    }
}
