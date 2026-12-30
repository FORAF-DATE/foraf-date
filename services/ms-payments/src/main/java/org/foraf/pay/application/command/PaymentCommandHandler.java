package org.foraf.pay.application.command;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import org.foraf.pay.application.port.Appointments;
import org.foraf.pay.application.port.GatewayRejectedException;
import org.foraf.pay.application.port.GatewayUnavailableException;
import org.foraf.pay.application.port.PaymentConflictException;
import org.foraf.pay.application.port.PaymentGateway;
import org.foraf.pay.application.port.PaymentNotFoundException;
import org.foraf.pay.application.port.PaymentRepository;
import org.foraf.pay.application.port.RequestKey;
import org.foraf.pay.application.port.StandardPrice;
import org.foraf.pay.domain.Movement;
import org.foraf.pay.domain.Payment;
import org.foraf.pay.domain.PaymentMethod;
import org.foraf.pay.domain.PaymentStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Starts, cancels and registers payments. Nothing is charged unless the appointment is payable and has a price. */
@Service
public class PaymentCommandHandler {

    private static final Logger log = LoggerFactory.getLogger(PaymentCommandHandler.class);

    public record Caller(UUID userId, String token) {
    }

    /** @param clientSecret lets the client send the card straight to the gateway */
    public record Started(Payment payment, String clientSecret) {
    }

    private final PaymentRepository payments;
    private final PaymentGateway gateway;
    private final Appointments appointments;
    private final StandardPrice prices;
    private final PaymentResolutionHandler resolution;
    private final Clock clock = Clock.systemUTC();

    public PaymentCommandHandler(PaymentRepository payments, PaymentGateway gateway, Appointments appointments,
                                 StandardPrice prices, PaymentResolutionHandler resolution) {
        this.payments = payments;
        this.gateway = gateway;
        this.appointments = appointments;
        this.prices = prices;
        this.resolution = resolution;
    }

    public Started startOnline(UUID appointmentId, String key, Caller patient) {
        // Asking again while the attempt is alive continues it, instead of being refused as already being paid.
        Optional<Payment> alive = payments.findByAppointment(appointmentId)
                .filter(found -> found.patientId().equals(patient.userId())
                        && found.method() == PaymentMethod.ONLINE && found.status() == PaymentStatus.PROCESSING);
        if (alive.isPresent()) {
            Payment current = settled(alive.get());
            if (current.status() == PaymentStatus.PROCESSING) {
                return open(current);
            }
            if (current.status() == PaymentStatus.PAID) {
                throw new PaymentConflictException("The appointment is already paid");
            }
        }
        Appointments.Payability appointment = payable(appointmentId);
        if (!appointment.patientId().equals(patient.userId())) {
            throw new PaymentNotFoundException("The appointment does not exist");
        }
        StandardPrice.Price price = price(patient);
        appointments.extendHold(appointmentId, Appointments.Extension.PAYING);
        Payment payment = payments.create(Payment.online(appointmentId, patient.userId(), price.amountCents(),
                price.currency(), patient.userId(), clock.instant()), null, request(patient, key, "ONLINE", appointmentId));
        if (payment.status() != PaymentStatus.PROCESSING) {
            throw new PaymentConflictException("That attempt is over; start a new one");
        }
        return open(payment);
    }

    /** The card may have been charged already without the gateway having said so yet: it is asked before the form. */
    private Payment settled(Payment payment) {
        if (payment.providerPaymentId() == null) {
            return payment;
        }
        try {
            resolution.reconcile(payment.id());
        } catch (RuntimeException unsettled) {
            // The notice or the next reconciliation settles it.
            log.warn("Payment {} could not be settled yet", payment.id(), unsettled);
        }
        return payments.findById(payment.id()).orElse(payment);
    }

    /** Money received at the desk. */
    public Payment registerAtCounter(UUID appointmentId, String key, Caller staff) {
        RequestKey request = request(staff, key, "COUNTER", appointmentId);
        Optional<Payment> repeated = payments.findByAppointment(appointmentId).filter(found ->
                found.method() == PaymentMethod.COUNTER && found.registeredBy().equals(staff.userId()));
        if (repeated.isPresent()) {
            return repeated.get();
        }
        Appointments.Payability appointment = payable(appointmentId);
        StandardPrice.Price price = price(staff);
        // Keeps the slot until MS-Appointments hears of the payment and confirms it.
        appointments.extendHold(appointmentId, Appointments.Extension.PAYING);
        Instant now = clock.instant();
        Payment payment = Payment.atCounter(appointmentId, appointment.patientId(), price.amountCents(),
                price.currency(), staff.userId(), now);
        return payments.create(payment, Movement.charge(payment, staff.userId(), now), request);
    }

    public Payment cancel(UUID paymentId, Caller patient) {
        Payment payment = payments.findById(paymentId)
                .filter(found -> found.patientId().equals(patient.userId()))
                .orElseThrow(() -> new PaymentNotFoundException("The payment does not exist"));
        Payment cancelled = resolution.abandon(payment);
        // Not when the money had already been taken: then the appointment is confirmed.
        // Nor when another attempt is in progress for the same appointment.
        if (cancelled.status() == PaymentStatus.CANCELLED
                && payments.findByAppointment(cancelled.appointmentId()).isEmpty()) {
            release(cancelled.appointmentId());
        }
        return cancelled;
    }

    private void release(UUID appointmentId) {
        try {
            appointments.releaseHold(appointmentId);
        } catch (RuntimeException unavailable) {
            // The hold still ends by itself.
            log.warn("The slot of appointment {} could not be released", appointmentId, unavailable);
        }
    }

    private Appointments.Payability payable(UUID appointmentId) {
        Appointments.Payability appointment = appointments.payability(appointmentId);
        if (!appointment.payable()) {
            throw new PaymentConflictException("The appointment cannot be paid");
        }
        return appointment;
    }

    private StandardPrice.Price price(Caller caller) {
        StandardPrice.Price price = prices.current(caller.token());
        if (price.amountCents() <= 0) {
            throw new PaymentConflictException("The price has not been set yet");
        }
        return price;
    }

    private Started open(Payment payment) {
        PaymentGateway.Attempt attempt;
        try {
            attempt = gateway.open(payment);
        } catch (GatewayUnavailableException failure) {
            giveUp(payment);
            keepSlot(payment.appointmentId());
            throw failure;
        } catch (GatewayRejectedException failure) {
            giveUp(payment);
            throw failure;
        }
        if (payment.providerPaymentId() != null) {
            return new Started(payment, attempt.clientSecret());
        }
        Payment referenced = payment.withProviderPaymentId(attempt.reference(), clock.instant());
        payments.update(referenced, null);
        return new Started(referenced, attempt.clientSecret());
    }

    /** The client never received the secret of a new attempt, so it cannot have paid. */
    private void giveUp(Payment payment) {
        if (payment.providerPaymentId() == null) {
            resolution.discard(payment);
        }
    }

    private void keepSlot(UUID appointmentId) {
        try {
            appointments.extendHold(appointmentId, Appointments.Extension.FAILURE);
        } catch (RuntimeException unavailable) {
            // The client can still ask MS-Appointments, which checks this service itself.
            log.warn("The slot of appointment {} could not be kept", appointmentId, unavailable);
        }
    }

    private static RequestKey request(Caller caller, String key, String method, UUID appointmentId) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest((method + ":" + appointmentId).getBytes(StandardCharsets.UTF_8));
            return new RequestKey(caller.userId(), key, HexFormat.of().formatHex(hash));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
