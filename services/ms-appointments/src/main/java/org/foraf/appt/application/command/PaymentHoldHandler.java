package org.foraf.appt.application.command;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import org.foraf.appt.application.port.AppointmentRepository;
import org.foraf.appt.application.port.NotFoundException;
import org.foraf.appt.application.port.PaymentService;
import org.foraf.appt.application.query.AppointmentQueryHandler;
import org.foraf.appt.domain.ActorType;
import org.foraf.appt.domain.Appointment;
import org.foraf.appt.domain.RuleViolationException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Keeps a held slot while it is being paid, and longer when the payment system fails. */
@Service
public class PaymentHoldHandler {

    public enum Reason { PAYING, FAILURE }

    private final AppointmentRepository appointments;
    private final AppointmentQueryHandler queries;
    private final PaymentService payments;
    private final Duration paying;
    private final Duration failure;
    private final boolean required;
    private final Clock clock;

    public PaymentHoldHandler(AppointmentRepository appointments, AppointmentQueryHandler queries,
                              PaymentService payments, Clock clock,
                              @Value("${appt.payment.paying-hold}") Duration paying,
                              @Value("${appt.payment.failure-hold}") Duration failure,
                              @Value("${appt.payment.required}") boolean required) {
        this.appointments = appointments;
        this.queries = queries;
        this.payments = payments;
        this.clock = clock;
        this.paying = paying;
        this.failure = failure;
        this.required = required;
    }

    /** Asked by MS-Payments, which knows whether the gateway failed. */
    @Transactional
    public void extend(UUID appointmentId, Reason reason) {
        Appointment hold = appointments.findById(appointmentId)
                .orElseThrow(() -> new NotFoundException("The appointment does not exist"));
        extend(hold, reason == Reason.PAYING ? paying : failure);
    }

    /** Asked by a client that could not reach MS-Payments: the server checks it before believing it. */
    public Appointment paymentsUnreachable(UUID appointmentId, UUID callerId, ActorType actor) {
        Appointment hold = queries.require(appointmentId, callerId, actor);
        if (!required || payments.available()) {
            throw new RuleViolationException(RuleViolationException.Code.PAYMENTS_AVAILABLE,
                    "The payment system is available");
        }
        extend(hold, failure);
        return queries.require(appointmentId, callerId, actor);
    }

    private void extend(Appointment hold, Duration extension) {
        // However many times it is asked, one hold never lasts longer than both extensions together.
        var limit = appointments.holdLimit(hold.id(), paying.plus(failure));
        appointments.extendHold(hold.id(), hold.extendedHold(extension, limit, clock.instant()));
    }
}
